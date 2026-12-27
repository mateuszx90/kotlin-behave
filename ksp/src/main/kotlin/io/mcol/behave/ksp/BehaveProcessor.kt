package io.mcol.behave.ksp

import com.google.devtools.ksp.getAllSuperTypes
import com.google.devtools.ksp.getDeclaredFunctions
import com.google.devtools.ksp.processing.CodeGenerator
import com.google.devtools.ksp.processing.Dependencies
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.processing.Resolver
import com.google.devtools.ksp.processing.SymbolProcessor
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSAnnotated
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSClassifierReference
import com.google.devtools.ksp.symbol.KSFile
import com.google.devtools.ksp.symbol.KSFunctionDeclaration
import com.google.devtools.ksp.symbol.KSType
import com.google.devtools.ksp.symbol.Modifier
import io.mcol.behave.gherkin.FeatureFileParser
import io.mcol.behave.gherkin.MethodNameGenerator
import io.mcol.behave.gherkin.StepExpressions
import io.mcol.behave.gherkin.StepSignature
import io.mcol.behave.gherkin.StepValue
import java.io.File

/**
 * Key for matching a generated step method against a mixin method.
 * name + canonical parameter type names. Reading the docs: param types are simple names
 * (kotlin.* stripped). Suspend modifier is not part of the key — mixin authors are
 * expected to declare `suspend fun`.
 */
private data class MixinMethodKey(val name: String, val paramTypes: List<String>)

private data class MixinInfo(val qualifiedName: String, val simpleName: String)

/**
 * Identity of a generated data-table row class within the compilation: its package plus its
 * simple name. Two feature files that share a data-table step (through a `@StepsMixin`) both
 * want to emit the row class the step's `List<XxxRow>` parameter refers to; since they land in
 * the same package the second declaration is a `Redeclaration` compile error. Keyed emission
 * lets the processor declare each identical row class exactly once and reference it from the rest.
 */
private data class RowClassKey(val packageName: String, val simpleName: String)

/** Matches KSP's rendering of an unresolved type, e.g. `<ERROR TYPE: FooRow>`, capturing `FooRow`. */
private val ERROR_TYPE_REGEX = Regex("""<ERROR TYPE:\s*([^>]+)>""")

private data class TypeConverterInfo(
    val functionName: String, // simple name
    val qualifiedName: String, // fully qualified name
    val returnType: String,
    val paramCount: Int, // number of parameters the converter function takes
)

/** The `path` of the class's `@BehaveFeature`, or null when it has none. */
private fun featurePathOf(classDecl: KSClassDeclaration): String? = classDecl.annotations
    .firstOrNull { it.shortName.asString() == "BehaveFeature" }
    ?.arguments
    ?.firstOrNull { it.name?.asString() == "path" }
    ?.value as? String

private data class StepBuildContext(
    val typeMappings: List<io.mcol.behave.ksp.CodeGenerator.TypeMapping>,
    val templatesByNormKey: Map<String, List<FeatureFileParser.ParsedStep>>,
    val behaveCasts: Map<String, Set<Int>>,
    val typeConversions: Map<String, Map<Int, String>>,
    val classDecl: KSClassDeclaration,
    val typeConverters: Map<String, TypeConverterInfo>,
    val resolver: Resolver,
    val allStepInstances: List<FeatureFileParser.RawStep> = emptyList(), // every concrete step (Examples rows + standalone)
)

@Suppress("TooManyFunctions") // one KSP pipeline split into small focused parse/validate/emit helpers
internal class BehaveProcessor(
    private val codeGenerator: CodeGenerator,
    private val logger: KSPLogger,
    private val options: Map<String, String>,
    private val projectDir: String,
) : SymbolProcessor {

    private var mixinRegistry: Map<MixinMethodKey, MixinInfo> = emptyMap()

    // Files that declare `@StepsMixin` interfaces. Every generated spec must declare a
    // dependency on these (and run in aggregating mode) so that adding, removing, or
    // editing a mixin invalidates the cached spec output.
    private var mixinSourceFiles: List<KSFile> = emptyList()

    // Generated method name -> set of qualified `*Steps` class names that declare that step.
    // Used to detect cross-feature duplication that the user hasn't covered with @StepsMixin.
    private var stepToFeatures: Map<String, Set<String>> = emptyMap()

    // Row classes already declared in this process() run, by identity → column names. The first
    // feature (in a deterministic order) to need a given row class declares it; later features
    // sharing the same identity reference it instead of redeclaring it. A same-identity clash
    // with a DIFFERENT column set is a genuine conflict and is reported as an error.
    private val emittedRowClasses = mutableMapOf<RowClassKey, List<String>>()

    // Every table this compilation can use, for the classes annotated with @StepIndex.
    private val indexedTables = mutableListOf<io.mcol.behave.ksp.CodeGenerator.IndexedTable>()

    override fun process(resolver: Resolver): List<KSAnnotated> {
        val mixins = collectMixins(resolver)
        mixinRegistry = buildMixinRegistry(mixins)
        mixinSourceFiles = mixins.mapNotNull { it.containingFile }.distinct()

        val featureAnnotation = "io.mcol.behave.annotations.BehaveFeature"
        val featureSourceSets = FeatureSourceSets.from(options)
        val sharedSpec = SharedSpec.from(options)
        val classes = resolver.getSymbolsWithAnnotation(featureAnnotation)
            .filterIsInstance<KSClassDeclaration>()
            .mapNotNull { classDecl ->
                // A feature limited to other source sets (`behave { feature(path, ...) }`) gets no
                // binding here — no anchor, no test class.
                val runsHere = featurePathOf(classDecl)?.let(featureSourceSets::runsHere) ?: true
                val shared = sharedSpec != null && sharedSpec.owns(classDecl.containingFile)
                val emission = when {
                    runsHere && shared -> Emission.SHARED
                    runsHere -> Emission.SINGLE_FILE
                    // Its spec is shared, though, and the writer compilation is the only one
                    // producing it: every target — listed or not — compiles the class against it.
                    shared && sharedSpec!!.writer -> Emission.SHARED_SPEC_ONLY
                    else -> null
                }
                emission?.let { classDecl to it }
            }
            // Row-class ownership goes to the first declarer, so the order must be deterministic and
            // independent of the one KSP hands symbols back in. Shared specs come first: a per-target
            // spec can reference a row class declared in commonTest, never the other way round.
            .sortedWith(
                compareBy(
                    { (_, emission) -> emission == Emission.SINGLE_FILE },
                    { (classDecl, _) -> classDecl.qualifiedName?.asString() ?: classDecl.simpleName.asString() },
                ),
            )
            .toList()

        stepToFeatures = buildStepToFeaturesMap(classes.map { it.first })

        // Collect all @TypeConverter functions
        val typeConverters = collectTypeConverters(resolver)

        emittedRowClasses.clear()
        indexedTables.clear()
        for ((classDecl, emission) in classes) {
            processClass(classDecl, resolver, typeConverters, emission, sharedSpec)
        }
        writeStepIndexes(resolver, classes.mapNotNull { it.first.containingFile })

        return emptyList()
    }

    /** `<Class>StepIndex` for every class with `@StepIndex`. */
    private fun writeStepIndexes(resolver: Resolver, featureFiles: List<KSFile>) {
        resolver.getSymbolsWithAnnotation("io.mcol.behave.annotations.StepIndex").filterIsInstance<KSClassDeclaration>().forEach { asking ->
            val packageName = asking.packageName.asString()
            val name = "${asking.simpleName.asString()}StepIndex"
            val sources = (listOfNotNull(asking.containingFile) + featureFiles + mixinSourceFiles).distinct()
            codeGenerator.write(
                packageName,
                name,
                io.mcol.behave.ksp.CodeGenerator.renderIndex(packageName, name, indexedTables),
                Dependencies(aggregating = true, sources = sources.toTypedArray()),
            )
        }
    }

    /** What [processClass] emits for a class — see [SharedSpec]. */
    private enum class Emission {
        /** Spec and binding in one generated file: a plain JVM module, or a class of a per-target source set. */
        SINGLE_FILE,

        /** Spec into the shared directory (writer only), binding into this compilation. */
        SHARED,

        /** Spec into the shared directory only: the feature does not run in this compilation. */
        SHARED_SPEC_ONLY,
    }

    /**
     * Pass 1 helper: parse every feature file once and record which generated method names
     * each `*Steps` class will need. Used by [validateDivergence] in pass 2.
     */
    private fun buildStepToFeaturesMap(featureSymbols: List<KSClassDeclaration>): Map<String, Set<String>> {
        val map = mutableMapOf<String, MutableSet<String>>()
        featureSymbols.mapNotNull(::extractFeatureSteps).forEach { (qName, methodNames) ->
            methodNames.forEach { name -> map.getOrPut(name) { mutableSetOf() }.add(qName) }
        }
        return map
    }

    private fun extractFeatureSteps(classDecl: KSClassDeclaration): Pair<String, Set<String>>? {
        val qName = classDecl.qualifiedName?.asString() ?: return null
        val featureFile = resolveFeatureFile(classDecl)?.takeIf { it.exists() } ?: return null
        val parsed = runCatching { FeatureFileParser.parse(featureFile.readText()) }
            .getOrNull()
            ?.takeUnless { it.hasErrors }
            ?: return null
        val stepPairs = parsed.steps.map { it.keyword to it.text }
        return qName to MethodNameGenerator.resolveCollisions(stepPairs).toSet()
    }

    private fun resolveFeatureFile(classDecl: KSClassDeclaration): File? {
        val path = featurePathOf(classDecl) ?: return null
        val featureDir = options["behave.featureDir"] ?: "src/commonTest/resources"
        return File(projectDir, "$featureDir/$path")
    }

    /**
     * For every step in this feature that's NOT inherited from a mixin and IS declared by
     * another feature step file, require the override to carry `@DivergentStep`.
     * Otherwise emit an error pointing users to either extract a mixin or annotate explicitly.
     */
    private fun validateDivergence(
        generatedSteps: List<io.mcol.behave.ksp.CodeGenerator.GeneratedStep>,
        inheritedMethodNames: Set<String>,
        classDecl: KSClassDeclaration,
    ) {
        val classQName = classDecl.qualifiedName?.asString() ?: return
        // The class's own functions first, then every supertype's: the step bodies (and the
        // @DivergentStep on them) may sit on a shared base class, e.g. one in `commonTest`, with
        // the per-target @BehaveFeature subclass only inheriting them.
        val declaredFuncs = classDecl.getDeclaredFunctions().toList() +
            classDecl.getAllSuperTypes()
                .mapNotNull { it.declaration as? KSClassDeclaration }
                .flatMap { it.getDeclaredFunctions() }
                .toList()
        generatedSteps.forEach { step ->
            validateStepDivergence(step, inheritedMethodNames, classQName, declaredFuncs, classDecl)
        }
    }

    private fun validateStepDivergence(
        step: io.mcol.behave.ksp.CodeGenerator.GeneratedStep,
        inheritedMethodNames: Set<String>,
        classQName: String,
        declaredFuncs: List<KSFunctionDeclaration>,
        classDecl: KSClassDeclaration,
    ) {
        val candidates = declaredFuncs.filter { it.simpleName.asString() == step.methodName }
        val implMethod = candidates.firstOrNull()
        val hasDivergent = candidates.any { func ->
            func.annotations.any { it.shortName.asString() == "DivergentStep" }
        }
        val check = Validation.checkDivergence(
            methodName = step.methodName,
            originalKeyword = step.originalKeyword,
            originalText = step.originalText,
            inheritedMethodNames = inheritedMethodNames,
            sharers = stepToFeatures[step.methodName].orEmpty(),
            thisClassName = classQName,
            hasDivergentAnnotation = hasDivergent,
        )
        check.errorMessage?.let { logger.error(it, implMethod ?: classDecl) }
    }

    private fun collectMixins(resolver: Resolver): List<KSClassDeclaration> {
        val mixinAnnotation = "io.mcol.behave.annotations.StepsMixin"
        return resolver.getSymbolsWithAnnotation(mixinAnnotation)
            .filterIsInstance<KSClassDeclaration>()
            .filter { it.classKind == ClassKind.INTERFACE }
            .toList()
    }

    private fun collectTypeConverters(resolver: Resolver): Map<String, TypeConverterInfo> {
        // Map from target type FQN to converter function info
        val converters = mutableMapOf<String, TypeConverterInfo>()
        val converterAnnotation = "io.mcol.behave.annotations.TypeConverter"
        resolver.getSymbolsWithAnnotation(converterAnnotation)
            .filterIsInstance<KSFunctionDeclaration>()
            .forEach { func ->
                val returnType = func.returnType?.resolve()
                if (returnType != null) {
                    val returnTypeName = buildString {
                        val decl = returnType.declaration
                        val pkg = (decl as? KSClassDeclaration)?.packageName?.asString() ?: ""
                        if (pkg.isNotEmpty()) {
                            append(pkg)
                            append(".")
                        }
                        append(decl.simpleName.asString())
                    }
                    val funcName = func.simpleName.asString()
                    val funcPkg = func.packageName.asString()
                    val qualifiedName = if (funcPkg.isNotEmpty()) {
                        "$funcPkg.$funcName"
                    } else {
                        funcName
                    }
                    val paramCount = func.parameters.size
                    converters[returnTypeName] = TypeConverterInfo(
                        functionName = funcName,
                        qualifiedName = qualifiedName,
                        returnType = returnTypeName,
                        paramCount = paramCount,
                    )
                }
            }
        return converters
    }

    private fun matchStepsToMixins(
        generatedSteps: List<io.mcol.behave.ksp.CodeGenerator.GeneratedStep>,
    ): Pair<Map<String, String>, LinkedHashSet<String>> {
        val inheritedByMethod = mutableMapOf<String, String>()
        val mixinSimpleNames = linkedSetOf<String>()
        for (step in generatedSteps) {
            val paramTypes = getConvertedParamTypes(step)
            val key = MixinMethodKey(step.methodName, paramTypes)
            val info = mixinRegistry[key] ?: continue
            inheritedByMethod[step.methodName] = info.qualifiedName
            mixinSimpleNames.add(info.qualifiedName)
        }
        return inheritedByMethod to mixinSimpleNames
    }

    private fun getConvertedParamTypes(step: io.mcol.behave.ksp.CodeGenerator.GeneratedStep): List<String> {
        val consumedIndices = mutableSetOf<Int>()
        for ((idx, converter) in step.typeConverters) {
            if (converter.paramCount > 1) {
                for (i in 1 until converter.paramCount) {
                    consumedIndices.add(idx + i)
                }
            }
        }

        return step.params.mapIndexed { idx, param ->
            if (idx in consumedIndices) {
                null
            } else {
                // A @Type / @TypeConverter target is carried as a FULLY-QUALIFIED name
                // (e.g. `io.mcol.demo.Item`), but the mixin registry keys every parameter by its
                // SIMPLE name (`canonicalTypeName` → `simpleDeclName`). Reduce the converted type to
                // its simple name too, otherwise a mixin step with a `@Type`-converted parameter never
                // matches and is wrongly treated as undeclared cross-feature divergence.
                step.typeConversions[idx]?.let { canonicalGeneratedParamType(it).substringAfterLast('.') }
                    ?: step.typeConverters[idx]?.returnType?.let { canonicalGeneratedParamType(it).substringAfterLast('.') }
                    ?: canonicalGeneratedParamType(param.typeName)
            }
        }.filterNotNull()
    }

    private fun buildMixinRegistry(mixins: List<KSClassDeclaration>): Map<MixinMethodKey, MixinInfo> {
        val registry = mutableMapOf<MixinMethodKey, MixinInfo>()
        for (mixin in mixins) {
            val qName = mixin.qualifiedName?.asString()
            if (qName == null) {
                logger.warn(
                    "@StepsMixin interface '${mixin.simpleName.asString()}' has no qualified name " +
                        "(likely in the default package) — skipped. Move it into a named package.",
                    mixin,
                )
                continue
            }
            val info = MixinInfo(qualifiedName = qName, simpleName = mixin.simpleName.asString())
            for (func in mixin.getDeclaredFunctions()) {
                if (func.isAbstract) continue // mixin entries must carry a default body to be useful
                val methodName = func.simpleName.asString()
                val paramTypes = func.parameters.map { canonicalTypeName(it.type.resolve()) }
                val key = MixinMethodKey(methodName, paramTypes)
                val prior = registry[key]
                val check = Validation.checkMixinClash(
                    methodName = methodName,
                    paramTypes = paramTypes,
                    newOwnerQualifiedName = qName,
                    priorOwnerQualifiedName = prior?.qualifiedName,
                )
                check.errorMessage?.let { logger.error(it, mixin) }
                if (check.shouldRegister) registry[key] = info
            }
        }
        return registry
    }

    /**
     * Reduce KSP type names to the same form `CodeGenerator` uses on the generated side.
     *
     * The generated side emits SIMPLE names for both the base type and every type argument
     * (e.g. `List<CalculatorGraphicRepresentationIsRow>`), so this must too — using the
     * declaration's simple name collapses `kotlin.collections.List` → `List` and
     * `io.mcol.foo.XxxRow` → `XxxRow` identically. Anything else leaves data-table steps
     * (`List<GeneratedRow>`) unmatched, and the spec redeclares a method the mixin provides.
     */
    private fun canonicalTypeName(type: KSType): String {
        val baseShort = simpleDeclName(type)
        if (type.arguments.isEmpty()) return baseShort
        val args = type.arguments.joinToString(", ") {
            it.type?.resolve()?.let { t -> canonicalTypeName(t) } ?: "*"
        }
        return "$baseShort<$args>"
    }

    /**
     * Simple name of a resolved type's declaration, recovering the written name for error types.
     *
     * A data-table row class (`List<XxxRow>`) is generated in a LATER KSP round, so a
     * `@StepsMixin` parameter that references it resolves to an error type in this round.
     * KSP renders that as `<ERROR TYPE: XxxRow>`; we unwrap it back to `XxxRow` so the mixin
     * key matches the generated step's `List<XxxRow>` signature instead of leaking the error
     * marker (which would make the spec redeclare a step the mixin already provides).
     */
    private fun simpleDeclName(type: KSType): String {
        val name = type.declaration.simpleName.asString()
        return ERROR_TYPE_REGEX.matchEntire(name)?.groupValues?.get(1)?.trim()?.substringAfterLast('.')
            ?: name
    }

    private fun processClass(
        classDecl: KSClassDeclaration,
        resolver: Resolver,
        typeConverters: Map<String, TypeConverterInfo>,
        emission: Emission = Emission.SINGLE_FILE,
        sharedSpec: SharedSpec? = null,
    ) {
        val className = classDecl.simpleName.asString()
        val packageName = classDecl.packageName.asString()

        // Read @BehaveFeature path
        val featureAnnotation = classDecl.annotations.first {
            it.shortName.asString() == "BehaveFeature"
        }
        val featurePath = featureAnnotation.arguments
            .first { it.name?.asString() == "path" }
            .value as String
        val generateTest = featureAnnotation.arguments
            .firstOrNull { it.name?.asString() == "generateTest" }
            ?.value as? Boolean ?: true

        // Read @Retry(times) — extra attempts for a failing scenario; absent → 0 (disabled).
        val retries = classDecl.annotations
            .firstOrNull { it.shortName.asString() == "Retry" }
            ?.arguments
            ?.firstOrNull { it.name?.asString() == "times" }
            ?.value as? Int ?: 0

        // Check which lifecycle interfaces the class implements — anywhere in its supertype
        // chain, so a shared base class (e.g. one in `commonTest` holding the step bodies) can
        // carry the ScenarioRunner / hooks and the per-target @BehaveFeature subclass stays thin.
        val superTypeNames = classDecl.getAllSuperTypes().mapNotNull { type ->
            type.declaration.qualifiedName?.asString()
        }.toSet()
        val hasScenarioRunner = "io.mcol.behave.steps.ScenarioRunner" in superTypeNames
        val hasBeforeScenario = "io.mcol.behave.steps.BeforeScenario" in superTypeNames ||
            "io.mcol.behave.steps.ScenarioHooks" in superTypeNames
        val hasAfterScenario = "io.mcol.behave.steps.AfterScenario" in superTypeNames ||
            "io.mcol.behave.steps.ScenarioHooks" in superTypeNames

        // Resolve feature file
        val featureDir = options["behave.featureDir"] ?: "src/commonTest/resources"
        val featureFile = File(projectDir, "$featureDir/$featurePath")
        if (!featureFile.exists()) {
            logger.error(
                "Feature file not found: ${featureFile.absolutePath}",
                classDecl,
            )
            return
        }

        // Read @BehaveType annotations
        val behaveTypes = classDecl.annotations
            .filter { it.shortName.asString() == "BehaveType" }
            .map { ann ->
                val placeholder = ann.arguments.firstOrNull { it.name?.asString() == "placeholder" }?.value as? String ?: ""
                val type = ann.arguments.firstOrNull { it.name?.asString() == "type" }?.value as? KSType
                val fields = (ann.arguments.firstOrNull { it.name?.asString() == "fields" }?.value as? List<*>)
                    ?.mapNotNull { it as? String } ?: emptyList()
                Triple(placeholder, type, fields)
            }.toList()

        // Validate @BehaveType entries
        for ((placeholder, type, fields) in behaveTypes) {
            if (type == null) continue
            val typeDecl = type.declaration as? KSClassDeclaration ?: continue
            val constructorParams = typeDecl.primaryConstructor?.parameters ?: emptyList()
            if (placeholder.isEmpty() && fields.isEmpty() && constructorParams.isEmpty()) {
                logger.error(
                    "@BehaveType auto-detect on type '${typeDecl.simpleName.asString()}' which has zero primary constructor parameters",
                    classDecl,
                )
            }
        }

        // Read @BehaveCast from implementing class methods
        val behaveCasts = mutableMapOf<String, Set<Int>>() // methodName -> set of param indices with @BehaveCast
        for (func in classDecl.getDeclaredFunctions()) {
            val funcName = func.simpleName.asString()
            val castIndices = func.parameters.mapIndexedNotNull { idx, param ->
                val hasCast = param.annotations.any { it.shortName.asString() == "BehaveCast" }
                if (hasCast) idx else null
            }.toSet()
            if (castIndices.isNotEmpty()) {
                behaveCasts[funcName] = castIndices
            }
        }

        // Read @Type from implementing class methods
        val typeConversions = resolveTypeConversions(classDecl)

        // Parse feature file
        val featureText = featureFile.readText()
        val parsed = FeatureFileParser.parse(featureText)
        for (error in parsed.errors) {
            logger.error("${featureFile.toURI()}:${error.line}: ${error.message}", classDecl)
        }
        if (parsed.hasErrors) return

        // Resolve type mappings
        val typeMappings = resolveTypeMappings(behaveTypes, resolver)

        // Generate method names with collision resolution
        val stepPairs = parsed.steps.map { it.keyword to it.text }
        val methodNames = MethodNameGenerator.resolveCollisions(stepPairs)

        // Build a map from normalised key to all pre-dedup template texts (for type unification)
        val templatesByNormKey = parsed.allStepTemplates.groupBy {
            FeatureFileParser.normalise(it.keyword, it.text)
        }

        // Build GeneratedStep list
        val buildContext = StepBuildContext(
            typeMappings = typeMappings,
            templatesByNormKey = templatesByNormKey,
            behaveCasts = behaveCasts,
            typeConversions = typeConversions,
            classDecl = classDecl,
            typeConverters = typeConverters,
            resolver = resolver,
            allStepInstances = parsed.allStepInstances,
        )
        val generatedSteps = parsed.steps.mapIndexed { i, step ->
            buildGeneratedStep(step, methodNames[i], buildContext)
        }

        // Validate concrete values against declared placeholder types (and enum constants)
        val enumConstants = collectEnumConstants(classDecl)
        validateTypes(generatedSteps, parsed.allStepInstances, classDecl, behaveCasts, enumConstants)

        // A step seen both with and without a | table | generates one binding shape; the other
        // usage fails at runtime (params.dataTable!! NPE, or a dropped table).
        dataTableConflictErrors(templatesByNormKey).forEach { logger.error(it, classDecl) }

        // A @TypeConverter that reads more captured params than the step provides → runtime IOOBE.
        converterArityErrors(generatedSteps).forEach { logger.error(it, classDecl) }

        val rowClasses = buildRowClasses(generatedSteps, parsed.steps, packageName, classDecl)

        // Match each generated step against the mixin registry. A step whose
        // (methodName, paramTypes) matches a @StepsMixin method becomes "inherited" —
        // omitted from the spec's abstract methods, with the spec extending that mixin.
        val (inheritedByMethod, mixinSimpleNames) = matchStepsToMixins(generatedSteps)

        // Detect cross-feature step duplication that's NOT covered by a mixin and NOT
        // explicitly marked @DivergentStep. Emits errors that fail the build.
        validateDivergence(generatedSteps, inheritedByMethod.keys, classDecl)

        val interfaceName = "${className}Spec"
        // An abstract @BehaveFeature class does not implement its spec itself (the pre-shared-spec
        // way of keeping step bodies in `commonTest`); its concrete anchor is generated next to the
        // binding in every compilation instead of being written by hand per target.
        val anchorOf = className.takeIf { Modifier.ABSTRACT in classDecl.modifiers }
        if (emission != Emission.SINGLE_FILE && anchorOf == null && generateTest && !implementsSpec(classDecl, interfaceName)) {
            return missingSpecError(logger, classDecl, className, interfaceName)
        }
        val testRunner = resolveTestRunner(options, logger, classDecl) ?: return
        // XCTest companion (kotlin-test flavour only): a Swift test class for features carrying the
        // configured tag, written to the directory the Gradle plugin passes.
        val xcTest = XcTestOptions.from(options)
        val emitXcTest = emission != Emission.SHARED_SPEC_ONLY &&
            testRunner == io.mcol.behave.ksp.CodeGenerator.TestRunner.KOTLIN_TEST &&
            xcTest != null &&
            io.mcol.behave.parser.GherkinParser.parse(featureFile.readText()).tags.contains(xcTest.tag)
        val iface = io.mcol.behave.ksp.CodeGenerator.GeneratedInterface(
            packageName = packageName,
            interfaceName = interfaceName,
            implementingClassName = anchorOf?.let { "${it}Impl" } ?: className,
            anchorOf = anchorOf,
            featurePath = featurePath,
            generateTest = generateTest,
            testRunner = testRunner,
            featureText = embeddedFeatureText(testRunner, featureText, options),
            scenarioNames = kotlinTestScenarioNames(testRunner, featureFile),
            retries = retries,
            hasScenarioRunner = hasScenarioRunner,
            hasBeforeScenario = hasBeforeScenario,
            hasAfterScenario = hasAfterScenario,
            steps = generatedSteps,
            rowClasses = rowClasses,
            inheritedMixins = mixinSimpleNames.toList(),
            inheritedMethodNames = inheritedByMethod.keys.toSet(),
            bodyInMixin = inheritedByMethod - methodsWrittenIn(classDecl),
            xcTestEntry = emitXcTest,
        )

        if (emitXcTest && xcTest != null) {
            val swift = File(xcTest.swiftDir, "${className.removeSuffix("Steps")}GherkinTests.swift")
            swift.parentFile.mkdirs()
            swift.writeText(io.mcol.behave.ksp.CodeGenerator.renderSwiftXCTest(iface, xcTest.module))
            logger.info("kotlin-behave: wrote XCTest class ${swift.absolutePath}")
        }

        emit(iface, classDecl, emission, sharedSpec)
        if (emission != Emission.SHARED_SPEC_ONLY) index(iface, classDecl)
    }

    /** Lists the table for a `@StepIndex` class: every one whose Steps object generated code can make. */
    private fun index(iface: io.mcol.behave.ksp.CodeGenerator.GeneratedInterface, classDecl: KSClassDeclaration) {
        val canBeMade = iface.generateTest ||
            iface.anchorOf != null ||
            (implementsSpec(classDecl, iface.interfaceName) && canBeMadeWithoutValues(classDecl))
        if (canBeMade) indexedTables += io.mcol.behave.ksp.CodeGenerator.indexedTableOf(iface)
    }

    /** Names of the functions the class or a class it extends has a body for: over those, a mixin's body does not run. */
    private fun methodsWrittenIn(classDecl: KSClassDeclaration): Set<String> {
        val superClasses = classDecl.getAllSuperTypes().mapNotNull { it.declaration as? KSClassDeclaration }.filter { it.classKind == ClassKind.CLASS }
        return (sequenceOf(classDecl) + superClasses).flatMap { it.getDeclaredFunctions() }.map { it.simpleName.asString() }.toSet()
    }

    /** Writes what [emission] asks for: one file, or the shared spec (writer only) plus this compilation's binding. */
    private fun emit(
        iface: io.mcol.behave.ksp.CodeGenerator.GeneratedInterface,
        classDecl: KSClassDeclaration,
        emission: Emission,
        sharedSpec: SharedSpec?,
    ) {
        // Track every source that can change what the generated spec looks like:
        //  - the @BehaveFeature class file (always)
        //  - every @StepsMixin file in the compilation (any change affects what's inherited)
        // aggregating = true so that adding a NEW mixin file later also invalidates this output.
        val depSources = (listOfNotNull(classDecl.containingFile) + mixinSourceFiles).distinct()
        val dependencies = Dependencies(aggregating = true, sources = depSources.toTypedArray())
        when (emission) {
            Emission.SINGLE_FILE ->
                codeGenerator.write(iface.packageName, iface.interfaceName, io.mcol.behave.ksp.CodeGenerator.render(iface), dependencies)
            Emission.SHARED, Emission.SHARED_SPEC_ONLY -> {
                val shared = checkNotNull(sharedSpec)
                if (shared.writer) {
                    val file = shared.write(iface.packageName, iface.interfaceName, io.mcol.behave.ksp.CodeGenerator.renderSharedSpec(iface))
                    logger.info("kotlin-behave: wrote shared spec ${file.absolutePath}")
                }
                val binding = if (emission == Emission.SHARED) io.mcol.behave.ksp.CodeGenerator.renderBinding(iface) else ""
                if (binding.isNotEmpty()) {
                    codeGenerator.write(iface.packageName, io.mcol.behave.ksp.CodeGenerator.bindingFileName(iface), binding, dependencies)
                }
            }
        }
    }

    private fun buildGeneratedStep(
        step: FeatureFileParser.ParsedStep,
        methodName: String,
        ctx: StepBuildContext,
    ): io.mcol.behave.ksp.CodeGenerator.GeneratedStep {
        // Infer a unified Kotlin type for each outline <variable>, considering EVERY concrete
        // instance of this step (Examples rows + standalone literals). All values must agree on a
        // non-String type, otherwise the variable stays String.
        val varTypes = inferVariableTypes(step, ctx.allStepInstances)
        val params = resolveParams(step, ctx.typeMappings, ctx.classDecl, varTypes)
        // The same step written both with a quoted literal (`user type "a"`) and with a bare
        // outline variable (`user type <login>`) is one method, and the placeholder has to accept
        // what every one of them looks like at run time.
        val siblings = ctx.templatesByNormKey[FeatureFileParser.normalise(step.keyword, step.text)].orEmpty()
        val rawExpr = StepExpressions.of(step.text, varTypes, siblings.map { it.text }, ctx.allStepInstances.map { it.text })
        val castIndices = ctx.behaveCasts[methodName] ?: emptySet()
        val castParams = mutableMapOf<Int, String>()
        for (idx in castIndices) {
            if (idx < params.size) castParams[idx] = params[idx].typeName
        }
        val conversions = ctx.typeConversions[methodName] ?: emptyMap()

        // Separate enum conversions from custom type conversions
        val enumConversions = mutableMapOf<Int, String>()
        val customConverters = mutableMapOf<Int, io.mcol.behave.ksp.CodeGenerator.ConverterInfo>()
        for ((idx, typeName) in conversions) {
            val converterInfo = ctx.typeConverters[typeName]
            if (converterInfo != null) {
                customConverters[idx] = io.mcol.behave.ksp.CodeGenerator.ConverterInfo(
                    functionName = converterInfo.functionName,
                    qualifiedName = converterInfo.qualifiedName,
                    returnType = converterInfo.returnType,
                    paramCount = converterInfo.paramCount,
                )
            } else {
                // No custom converter found, assume it's an enum that uses valueOf()
                enumConversions[idx] = typeName
            }
        }

        return io.mcol.behave.ksp.CodeGenerator.GeneratedStep(
            methodName = methodName,
            params = params,
            stepExpression = rawExpr,
            originalKeyword = step.keyword,
            originalText = step.text,
            castParams = castParams,
            typeConversions = enumConversions,
            typeConverters = customConverters,
            hasDocString = step.hasDocString,
        )
    }

    private fun buildRowClasses(
        generatedSteps: List<io.mcol.behave.ksp.CodeGenerator.GeneratedStep>,
        parsedSteps: List<FeatureFileParser.ParsedStep>,
        packageName: String,
        classDecl: KSClassDeclaration,
    ): List<io.mcol.behave.ksp.CodeGenerator.GeneratedRowClass> = generatedSteps
        .filter { step ->
            step.params.any { param ->
                val innerType = param.typeName.removePrefix("List<").removeSuffix(">")
                param.typeName.startsWith("List<") && innerType.endsWith("Row")
            }
        }
        .map { step ->
            val listParam = step.params.first { it.typeName.startsWith("List<") }
            val rowClassName = listParam.typeName.removePrefix("List<").removeSuffix(">")
            val originalStep = parsedSteps.first { it.keyword == step.originalKeyword && it.text == step.originalText }
            val rowParams = originalStep.tableColumns.map { col ->
                io.mcol.behave.ksp.CodeGenerator.StepParam(name = col, typeName = "String")
            }
            // A qualified name (contains ".") is user-defined and already exists — never emit it.
            // Otherwise emit it only for the FIRST feature (in the deterministic process order)
            // that needs this identity; later features referencing the same shared step — e.g. one
            // provided by a @StepsMixin — reuse the single declaration instead of redeclaring it.
            val userDefined = rowClassName.contains(".")
            val shouldEmit = if (userDefined) {
                false
            } else {
                val key = RowClassKey(packageName, rowClassName)
                val columns = rowParams.map { it.name }
                val existing = emittedRowClasses[key]
                when {
                    existing == null -> {
                        emittedRowClasses[key] = columns
                        true
                    }
                    existing != columns -> {
                        logger.error(
                            "Data-table row class '$rowClassName' is generated with conflicting " +
                                "columns $existing vs $columns across feature files in package " +
                                "'$packageName'. Give the diverging steps distinct wording (distinct " +
                                "method names) so their row classes don't collide.",
                            classDecl,
                        )
                        false
                    }
                    else -> false
                }
            }
            io.mcol.behave.ksp.CodeGenerator.GeneratedRowClass(
                name = rowClassName,
                params = rowParams,
                shouldEmit = shouldEmit,
            )
        }

    private fun resolveTypeConversions(
        classDecl: KSClassDeclaration,
    ): Map<String, Map<Int, String>> {
        val typeConversions = mutableMapOf<String, Map<Int, String>>()

        // Check class methods, inherited ones included: a step body may live in a base class.
        for (func in classDecl.getAllFunctions()) {
            val conversions = extractTypeConversions(func)
            if (conversions.isNotEmpty()) {
                typeConversions[func.simpleName.asString()] = conversions
            }
        }

        // Also check @StepsMixin interfaces
        for (superType in classDecl.superTypes) {
            val superTypeDecl = superType.resolve().declaration as? KSClassDeclaration ?: continue
            if (superTypeDecl.classKind != ClassKind.INTERFACE) continue
            val isMixin = superTypeDecl.annotations.any { it.shortName.asString() == "StepsMixin" }
            if (!isMixin) continue

            for (func in superTypeDecl.getDeclaredFunctions()) {
                val conversions = extractTypeConversions(func)
                if (conversions.isNotEmpty()) {
                    typeConversions[func.simpleName.asString()] = conversions
                }
            }
        }

        return typeConversions
    }

    private fun extractTypeConversions(func: KSFunctionDeclaration): Map<Int, String> {
        val conversions = mutableMapOf<Int, String>()
        for ((idx, param) in func.parameters.withIndex()) {
            val typeAnnotation = param.annotations.firstOrNull { it.shortName.asString() == "Type" }
            if (typeAnnotation != null) {
                val typeArg = typeAnnotation.arguments.firstOrNull { it.name?.asString() == "type" }
                if (typeArg != null) {
                    val typeValue = typeArg.value
                    if (typeValue is KSType) {
                        val typeName = buildString {
                            val decl = typeValue.declaration
                            val pkg = (decl as? KSClassDeclaration)?.packageName?.asString() ?: ""
                            if (pkg.isNotEmpty()) {
                                append(pkg)
                                append(".")
                            }
                            append(decl.simpleName.asString())
                        }
                        conversions[idx] = typeName
                    }
                }
            }
        }
        return conversions
    }

    private fun resolveTypeMappings(
        behaveTypes: List<Triple<String, KSType?, List<String>>>,
        resolver: Resolver,
    ): List<io.mcol.behave.ksp.CodeGenerator.TypeMapping> {
        return behaveTypes.mapNotNull { (placeholder, type, fields) ->
            val typeDecl = type?.declaration as? KSClassDeclaration ?: return@mapNotNull null
            val typeName = buildString {
                val pkg = typeDecl.packageName.asString()
                if (pkg.isNotEmpty()) {
                    append(pkg)
                    append(".")
                }
                append(typeDecl.simpleName.asString())
            }
            val constructorParams = typeDecl.primaryConstructor?.parameters
                ?.map { it.name?.asString() ?: "" } ?: emptyList()
            val resolvedFields = if (fields.isNotEmpty()) fields else constructorParams
            io.mcol.behave.ksp.CodeGenerator.TypeMapping(
                placeholder = placeholder,
                typeName = typeName,
                fields = resolvedFields,
            )
        }
    }

    /**
     * Infer a unified Kotlin type for each outline `<variable>` in [step], scanning EVERY concrete
     * instance in [allRawSteps] (Examples-table rows AND standalone literal steps that share this
     * step's shape). Delegates to the shared [io.mcol.behave.gherkin.GherkinTypes] so the IntelliJ
     * plugin computes identical types.
     */
    private fun inferVariableTypes(
        step: FeatureFileParser.ParsedStep,
        allRawSteps: List<FeatureFileParser.RawStep>,
    ): Map<String, String> = io.mcol.behave.gherkin.GherkinTypes.inferVariableTypes(
        templateText = step.text,
        instanceTexts = allRawSteps.map { it.text },
    )

    private fun resolveParams(
        step: FeatureFileParser.ParsedStep,
        typeMappings: List<io.mcol.behave.ksp.CodeGenerator.TypeMapping>,
        classDecl: KSClassDeclaration,
        varTypes: Map<String, String> = emptyMap(),
    ): List<io.mcol.behave.ksp.CodeGenerator.StepParam> {
        // Always extract inline params (quoted literals, {placeholders}, <variables>)
        val inlineParams = resolveInlineParams(step.text, typeMappings, varTypes)
        if (!step.hasDataTable) return inlineParams
        // DataTable steps: prepend any inline string params before the rows param
        return inlineParams + resolveDataTableParams(step, typeMappings)
    }

    private fun resolveInlineParams(
        text: String,
        typeMappings: List<io.mcol.behave.ksp.CodeGenerator.TypeMapping>,
        varTypes: Map<String, String> = emptyMap(),
    ): List<io.mcol.behave.ksp.CodeGenerator.StepParam> {
        val written = StepValue.allOf(text, varTypes)
        val placeholders = written.filter { it.isPlaceholder }.map { it.written }

        // Field-based type mappings first: they group several {placeholders} into one typed parameter.
        val groups = typeMappings.filter { it.fields.isNotEmpty() && placeholders.containsAll(it.fields) }
        val params = groups.map { mapping ->
            io.mcol.behave.ksp.CodeGenerator.StepParam(
                name = mapping.typeName.substringAfterLast('.').replaceFirstChar { it.lowercase() },
                typeName = mapping.typeName,
            )
        }

        val customTypes = typeMappings.filter { it.placeholder.isNotEmpty() }
        return params + StepValue.allOf(text, varTypes, grouped = groups.flatMap { it.fields }.toSet()).map { value ->
            val custom = customTypes.firstOrNull { value.isPlaceholder && it.placeholder == value.written }
            io.mcol.behave.ksp.CodeGenerator.StepParam(value.name, custom?.typeName ?: value.type)
        }
    }

    private fun validateTypes(
        generatedSteps: List<io.mcol.behave.ksp.CodeGenerator.GeneratedStep>,
        allRawSteps: List<FeatureFileParser.RawStep>,
        classDecl: KSClassDeclaration,
        behaveCasts: Map<String, Set<Int>> = emptyMap(),
        enumConstants: Map<String, Set<String>> = emptyMap(),
    ) {
        if (allRawSteps.isEmpty()) return

        for (genStep in generatedSteps) {
            val placeholderTypes = TypeValidator.extractPlaceholderTypes(genStep.stepExpression)
            // Enum conversions ride on {string} placeholders, so a step may have enum params even
            // when no built-in {int}/{double}/… placeholder is present — don't skip on that alone.
            if (placeholderTypes.isEmpty() && genStep.typeConversions.isEmpty()) continue

            val castIndices = behaveCasts[genStep.methodName] ?: emptySet()

            val normalisedGen = FeatureFileParser.normalise(genStep.originalKeyword, genStep.originalText)
            val matchingRaw = allRawSteps.filter { raw ->
                FeatureFileParser.normalise(raw.keyword, raw.text) == normalisedGen
            }

            for (raw in matchingRaw) {
                val concreteValues = TypeValidator.extractConcreteValues(raw.text, genStep.originalText)
                for ((i, value) in concreteValues.withIndex()) {
                    if (i in castIndices) continue // @BehaveCast suppresses validation
                    val convType = genStep.typeConversions[i]
                    val enumConsts = convType?.let { enumConstants[it] }
                    when {
                        // Enum params: the generated code calls Enum.valueOf(value.uppercase()),
                        // which throws at runtime for an unknown constant. Reject it at compile time.
                        enumConsts != null ->
                            enumMismatchError(value, convType, enumConsts, raw)?.let { logger.error(it, classDecl) }
                        // Built-in scalar @Type (e.g. Duration) parsed via X.parse — validate the literal.
                        convType != null ->
                            builtinLiteralError(value, convType, raw)?.let { logger.error(it, classDecl) }
                        i < placeholderTypes.size ->
                            placeholderMismatchError(value, placeholderTypes[i], raw)?.let { logger.error(it, classDecl) }
                    }
                }
            }
        }
    }

    private fun resolveDataTableParams(
        step: FeatureFileParser.ParsedStep,
        typeMappings: List<io.mcol.behave.ksp.CodeGenerator.TypeMapping>,
    ): List<io.mcol.behave.ksp.CodeGenerator.StepParam> {
        val columns = step.tableColumns
        if (columns.isEmpty()) {
            return listOf(io.mcol.behave.ksp.CodeGenerator.StepParam("rows", "List<io.mcol.behave.model.DataTableRow>"))
        }

        // Check if a single type covers all columns
        val singleMatch = typeMappings.firstOrNull { mapping ->
            when {
                mapping.fields.isNotEmpty() -> mapping.fields.toSet() == columns.toSet()
                mapping.placeholder.isEmpty() -> columns.all { col ->
                    mapping.fields.isEmpty() || col in mapping.fields
                }
                else -> false
            }
        }

        if (singleMatch != null && typeMappings.size == 1) {
            return listOf(io.mcol.behave.ksp.CodeGenerator.StepParam("rows", "List<${singleMatch.typeName}>"))
        }

        // Multiple groups → generate a Row class
        return listOf(io.mcol.behave.ksp.CodeGenerator.StepParam("rows", "List<${StepSignature.rowClassName(step.text)}>"))
    }
}

/**
 * For every `@Type(SomeEnum::class)` parameter on [classDecl] (and its `@StepsMixin`
 * supertypes) whose target is an enum, collect that enum's constant names keyed by the same
 * qualified type name `extractTypeConversions` produces. Used to reject feature literals that
 * name no real constant — which would otherwise blow up at runtime inside `valueOf(...)`.
 */
private fun collectEnumConstants(classDecl: KSClassDeclaration): Map<String, Set<String>> {
    val result = mutableMapOf<String, Set<String>>()
    fun scan(func: KSFunctionDeclaration) {
        func.parameters.forEach { param ->
            val decl = param.annotations
                .firstOrNull { it.shortName.asString() == "Type" }
                ?.arguments?.firstOrNull { it.name?.asString() == "type" }?.value
                ?.let { it as? KSType }?.declaration as? KSClassDeclaration
            if (decl != null && decl.classKind == ClassKind.ENUM_CLASS) {
                val pkg = decl.packageName.asString()
                val typeName = if (pkg.isNotEmpty()) "$pkg.${decl.simpleName.asString()}" else decl.simpleName.asString()
                result[typeName] = decl.declarations
                    .filterIsInstance<KSClassDeclaration>()
                    .filter { it.classKind == ClassKind.ENUM_ENTRY }
                    .map { it.simpleName.asString() }
                    .toSet()
            }
        }
    }
    classDecl.getAllFunctions().forEach(::scan)
    classDecl.superTypes
        .mapNotNull { it.resolve().declaration as? KSClassDeclaration }
        .filter { it.classKind == ClassKind.INTERFACE && it.annotations.any { a -> a.shortName.asString() == "StepsMixin" } }
        .forEach { it.getDeclaredFunctions().forEach(::scan) }
    return result
}

/**
 * Detects a `@TypeConverter` that reads more captured parameters than its step provides. The
 * generated call reads `params[idx + paramCount - 1]`; when that index is past the step's
 * placeholder count it throws IndexOutOfBounds at runtime (and compiles silently whenever the
 * surplus parameters are String-typed). Returns one diagnostic per offending converter.
 */
private fun converterArityErrors(
    generatedSteps: List<io.mcol.behave.ksp.CodeGenerator.GeneratedStep>,
): List<String> = generatedSteps.flatMap { step ->
    val placeholderCount = TypeValidator.extractPlaceholderTypes(step.stepExpression).size
    step.typeConverters.mapNotNull { (idx, converter) ->
        if (idx + converter.paramCount <= placeholderCount) {
            null
        } else {
            "@TypeConverter '${converter.functionName}' for step '${step.originalKeyword} ${step.originalText}' " +
                "reads ${converter.paramCount} parameter(s) starting at position ${idx + 1}, but the step " +
                "captures only $placeholderCount value(s). The generated call reads " +
                "params[${idx + converter.paramCount - 1}] and will throw IndexOutOfBounds at runtime. " +
                "Match the converter's parameters to the step's placeholders."
        }
    }
}

/**
 * Detects a step whose DataTable usage is inconsistent across the feature: the same step text
 * appears both with and without a `| table |`. The generated binding has a single shape, so the
 * other usage fails at runtime — `params.dataTable!!` NPEs when the table is absent, or an
 * unexpected table is silently dropped. Returns one diagnostic per conflicting step.
 */
private fun dataTableConflictErrors(
    templatesByNormKey: Map<String, List<FeatureFileParser.ParsedStep>>,
): List<String> = templatesByNormKey.values.mapNotNull { group ->
    if (group.map { it.hasDataTable }.distinct().size < 2) {
        null
    } else {
        val sample = group.first()
        "Inconsistent DataTable usage for step '${sample.keyword} ${sample.text}': it appears both " +
            "with and without a | table |. The generated binding reads params.dataTable!! and will fail " +
            "at runtime where the table is missing. Make the table present (or absent) in every scenario " +
            "that uses this step."
    }
}

// Per-value diagnostics. The RULE (and wording) lives in the shared io.mcol.behave.gherkin.ValueValidation,
// which the generated runtime conversions also use — so build-time and runtime can't disagree. These
// wrappers add the scenario/step context the runtime can't know.

/** Diagnostic for an enum literal that names no real constant; null when [value] is valid. */
private fun enumMismatchError(
    value: String,
    enumType: String,
    constants: Set<String>,
    raw: FeatureFileParser.RawStep,
): String? {
    val problem = io.mcol.behave.gherkin.ValueValidation.enumProblem(value, enumType.substringAfterLast('.'), constants)
        ?: return null
    return "Invalid enum value in scenario '${raw.scenarioName}': $problem in step '${raw.keyword} ${raw.text}'"
}

/**
 * Diagnostic for a built-in scalar `@Type` literal that its generated `parse(...)` call can't
 * accept; null when valid or when [typeName] isn't a known built-in scalar. Currently covers
 * `kotlin.time.Duration`, mirroring [io.mcol.behave.ksp.CodeGenerator.builtinScalarConversions].
 */
private fun builtinLiteralError(
    value: String,
    typeName: String,
    raw: FeatureFileParser.RawStep,
): String? {
    if (typeName != "kotlin.time.Duration") return null
    val problem = io.mcol.behave.gherkin.ValueValidation.durationProblem(value) ?: return null
    return "Invalid Duration literal in scenario '${raw.scenarioName}': $problem in step '${raw.keyword} ${raw.text}'"
}

/** Diagnostic for a concrete value that doesn't match its built-in placeholder type; null when valid. */
private fun placeholderMismatchError(
    value: String,
    expectedType: String,
    raw: FeatureFileParser.RawStep,
): String? {
    val pattern = TypeValidator.typeValidationPatterns[expectedType] ?: return null
    if (!pattern.matches(value)) {
        return "Type mismatch in scenario '${raw.scenarioName}': value '$value' does not match " +
            "{$expectedType} in step '${raw.keyword} ${raw.text}'"
    }
    // The regex accepts any run of digits, but the generated code parses {int}/{long} via
    // toInt()/toLong(), which overflow at runtime for values outside the Kotlin type's range.
    val problem = io.mcol.behave.gherkin.ValueValidation.numericRangeProblem(value, expectedType) ?: return null
    return "Numeric overflow in scenario '${raw.scenarioName}': $problem in step '${raw.keyword} ${raw.text}'"
}

/**
 * Which features run in which test source set. `behave.sourceSet` names the source set of the
 * compilation KSP runs for (`androidInstrumentedTest`, `iosSimulatorArm64Test`, ...; set per task
 * by the Gradle plugin); `behave.featureSourceSets` lists the restricted features as
 * `path=sourceSet,sourceSet;path=sourceSet` (from `behave { feature(path, ...) }`). A feature not
 * listed — or a compilation without a source set name — runs everywhere.
 */
internal class FeatureSourceSets(private val current: String?, private val allowed: Map<String, Set<String>>) {

    fun runsHere(featurePath: String): Boolean {
        val sourceSets = allowed[featurePath] ?: return true
        return current == null || current in sourceSets
    }

    companion object {
        const val SOURCE_SET_OPTION: String = "behave.sourceSet"
        const val FEATURE_SOURCE_SETS_OPTION: String = "behave.featureSourceSets"

        fun from(options: Map<String, String>): FeatureSourceSets {
            val allowed = options[FEATURE_SOURCE_SETS_OPTION].orEmpty()
                .split(';')
                .filter { '=' in it }
                .associate { entry ->
                    entry.substringBefore('=').trim() to
                        entry.substringAfter('=').split(',').map(String::trim).filter(String::isNotEmpty).toSet()
                }
            return FeatureSourceSets(options[SOURCE_SET_OPTION]?.takeIf(String::isNotBlank), allowed)
        }
    }
}

private fun CodeGenerator.write(packageName: String, fileName: String, source: String, dependencies: Dependencies) {
    createNewFile(dependencies = dependencies, packageName = packageName, fileName = fileName)
        .writer()
        .use { it.write(source) }
}

private fun missingSpecError(logger: KSPLogger, classDecl: KSClassDeclaration, className: String, interfaceName: String) {
    logger.error(
        "@BehaveFeature class $className must implement $interfaceName (generated into the shared " +
            "commonTest source directory by kotlin-behave) — or be abstract to get a generated anchor.",
        classDecl,
    )
}

/**
 * The JUnit 4 and kotlin-test classes always carry the feature source themselves: an instrumented
 * test APK and a native test binary have no classpath resources to read it from at run time. The
 * Kotest class does so unless `behave.embedFeatures=false` — it may be compiled for JS or wasm too.
 */
private fun embeddedFeatureText(
    testRunner: io.mcol.behave.ksp.CodeGenerator.TestRunner,
    featureText: String,
    options: Map<String, String>,
): String? {
    val embed = testRunner != io.mcol.behave.ksp.CodeGenerator.TestRunner.KOTEST || embedFeatures(options)
    return if (embed) featureText else null
}

/**
 * The kotlin-test class names one @Test per scenario; the runtime parser gives the exact list
 * (Scenario Outlines expanded) the binary will see in Feature.scenarios.
 */
private fun kotlinTestScenarioNames(
    testRunner: io.mcol.behave.ksp.CodeGenerator.TestRunner,
    featureFile: File,
): List<String> = if (testRunner == io.mcol.behave.ksp.CodeGenerator.TestRunner.KOTLIN_TEST) {
    io.mcol.behave.parser.GherkinParser.parse(featureFile.readText()).scenarios.map { it.name }
} else {
    emptyList()
}

private fun canonicalGeneratedParamType(typeName: String): String = typeName.removePrefix("kotlin.").removePrefix("kotlin.collections.")

/** True when generated code can write `ThisClass()`. */
private fun canBeMadeWithoutValues(classDecl: KSClassDeclaration): Boolean = Modifier.PRIVATE !in classDecl.modifiers &&
    classDecl.primaryConstructor?.let { made -> Modifier.PRIVATE !in made.modifiers && made.parameters.all { it.hasDefault } } != false

/** True when the class names its generated spec among its supertypes — resolved or not, the interface may not exist yet. */
private fun implementsSpec(classDecl: KSClassDeclaration, interfaceName: String): Boolean {
    val named = classDecl.superTypes.mapNotNull { (it.element as? KSClassifierReference)?.referencedName() }
    return interfaceName in named
}

/**
 * Shared-spec mode of a multiplatform module. The `*StepsSpec` interface (rows, methods, `steps { }`
 * dispatch) of a class in a shared source set is the same in every compilation, so one of them —
 * the writer — writes it once into [dir], a `commonTest` source directory the Gradle plugin
 * registers; the others only emit their binding. The class can then implement its spec in
 * `commonTest` and the IDE shows the interface where the class is.
 *
 * Options: `behave.sharedSpecDir` (absolute path; absent → mode off), `behave.sharedSpecWriter`
 * (`true` on the writer compilation) and `behave.sharedSourceDirs` (`;`-joined absolute paths of
 * the shared source directories; empty → every class is shared).
 */
internal class SharedSpec(val dir: File, val writer: Boolean, private val sourceDirs: List<String>) {

    fun owns(file: KSFile?): Boolean {
        val path = file?.filePath?.replace('\\', '/') ?: return false
        return sourceDirs.isEmpty() || sourceDirs.any { path.startsWith(it) }
    }

    /** Writes [text] as `<dir>/<package path>/<interfaceName>.kt`; an unchanged file is left alone so downstream tasks stay up to date. */
    fun write(packageName: String, interfaceName: String, text: String): File {
        val target = File(dir, packageName.replace('.', '/')).resolve("$interfaceName.kt")
        target.parentFile.mkdirs()
        if (!target.exists() || target.readText() != text) target.writeText(text)
        return target
    }

    companion object {
        const val DIR_OPTION: String = "behave.sharedSpecDir"
        const val WRITER_OPTION: String = "behave.sharedSpecWriter"
        const val SOURCE_DIRS_OPTION: String = "behave.sharedSourceDirs"

        fun from(options: Map<String, String>): SharedSpec? {
            val dir = options[DIR_OPTION]?.takeIf { it.isNotBlank() } ?: return null
            val sourceDirs = options[SOURCE_DIRS_OPTION].orEmpty()
                .split(';')
                .map { it.trim().replace('\\', '/').trimEnd('/') }
                .filter { it.isNotEmpty() }
                .map { "$it/" }
            return SharedSpec(File(dir), options[WRITER_OPTION]?.trim().equals("true", ignoreCase = true), sourceDirs)
        }
    }
}

/** KSP option selecting the generated test flavour — see [CodeGenerator.TestRunner]. */
internal const val RUNNER_OPTION: String = "behave.runner"

/**
 * The XCTest companion of the `kotlin-test` flavour. `behave.xctest.swiftDir` (absolute) switches
 * it on; `behave.xctest.module` names the framework the Swift file imports; features tagged
 * `behave.xctest.tag` (default `@e2e`) get a Swift test class and a public `<Base>XCTestEntry`.
 */
internal data class XcTestOptions(val swiftDir: File, val module: String, val tag: String) {
    companion object {
        const val SWIFT_DIR_OPTION: String = "behave.xctest.swiftDir"
        const val MODULE_OPTION: String = "behave.xctest.module"
        const val TAG_OPTION: String = "behave.xctest.tag"
        const val DEFAULT_TAG: String = "@e2e"

        fun from(options: Map<String, String>): XcTestOptions? {
            val dir = options[SWIFT_DIR_OPTION]?.takeIf { it.isNotBlank() } ?: return null
            val module = options[MODULE_OPTION]?.takeIf { it.isNotBlank() }
                ?: error("KSP option '$MODULE_OPTION' is required with '$SWIFT_DIR_OPTION': the framework the Swift tests import")
            val tag = options[TAG_OPTION]?.takeIf { it.isNotBlank() } ?: DEFAULT_TAG
            return XcTestOptions(File(dir), module, if (tag.startsWith("@")) tag else "@$tag")
        }
    }
}

/**
 * KSP option (default `true`) embedding the feature source into the Kotest `*GherkinTest` class;
 * `false` leaves reading it to the test classpath. The other flavours embed regardless.
 */
internal const val EMBED_FEATURES_OPTION: String = "behave.embedFeatures"

private fun embedFeatures(options: Map<String, String>): Boolean = !options[EMBED_FEATURES_OPTION]?.trim().equals("false", ignoreCase = true)

/**
 * The `behave.runner` option: `kotest` (default), `junit4` or `kotlin-test`. The Gradle plugin
 * sets `junit4` on Android instrumented KSP tasks, where only JUnit 4 can run, and `kotlin-test`
 * on Kotlin/Native test compilations, where only kotlin.test's runner can. Unknown values are an
 * error.
 */
private fun resolveTestRunner(
    options: Map<String, String>,
    logger: KSPLogger,
    classDecl: KSClassDeclaration,
): io.mcol.behave.ksp.CodeGenerator.TestRunner? {
    val raw = options[RUNNER_OPTION]
    return io.mcol.behave.ksp.CodeGenerator.TestRunner.parse(raw) ?: run {
        logger.error(
            "Unknown value '$raw' for KSP option '$RUNNER_OPTION' — expected one of " +
                io.mcol.behave.ksp.CodeGenerator.TestRunner.entries.joinToString { it.optionValue },
            classDecl,
        )
        null
    }
}
