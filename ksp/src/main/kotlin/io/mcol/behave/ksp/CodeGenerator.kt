package io.mcol.behave.ksp

import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.CodeBlock
import com.squareup.kotlinpoet.FileSpec
import com.squareup.kotlinpoet.FunSpec
import com.squareup.kotlinpoet.KModifier
import com.squareup.kotlinpoet.LambdaTypeName
import com.squareup.kotlinpoet.ParameterizedTypeName.Companion.parameterizedBy
import com.squareup.kotlinpoet.PropertySpec
import com.squareup.kotlinpoet.TypeName
import com.squareup.kotlinpoet.TypeSpec
import io.mcol.behave.gherkin.ScenarioTestNames
import io.mcol.behave.gherkin.StepExpressions
import io.mcol.behave.gherkin.StepSignature

/**
 * Generates Kotlin source text for the step definitions interface.
 *
 * The structural skeleton (file header, imports, data classes, the spec interface and its
 * suspend method signatures, the companion `steps()` factory, the generated top-level `val`
 * and the Kotest `*GherkinTest` class) is assembled with KotlinPoet. The step-routing bodies
 * inside the `steps { }` DSL are emitted as raw [CodeBlock]s built from literal text so that
 * fully-qualified converter call sites, `params[i] as T` casts and DataTable row mapping keep
 * exactly the same shape as before (KotlinPoet is not allowed to rewrite/shorten them).
 */
@Suppress("TooManyFunctions") // KotlinPoet assembly is split into small focused builder helpers
internal object CodeGenerator {
    data class TypeMapping(
        val placeholder: String, // e.g. "label" for {label}, or "" for field-based
        val typeName: String, // fully qualified type name
        val fields: List<String>, // field names for multi-field grouping; empty for placeholder mode
    )

    data class StepParam(
        val name: String,
        val typeName: String, // Kotlin type name (e.g. "String", "Int", "List<CatRow>")
    )

    data class ConverterInfo(
        val functionName: String, // simple name
        val qualifiedName: String, // fully qualified name (package.name)
        val returnType: String,
        val paramCount: Int,
    )

    data class GeneratedStep(
        val methodName: String,
        val params: List<StepParam>,
        val stepExpression: String, // regex-escaped pattern for the companion
        val originalKeyword: String,
        val originalText: String,
        val castParams: Map<Int, String> = emptyMap(), // param index → original narrow type (e.g. "Int")
        val typeConversions: Map<Int, String> = emptyMap(), // param index → fully qualified type name (e.g. "com.example.Item")
        val typeConverters: Map<Int, ConverterInfo> = emptyMap(), // param index → converter function and return type
        val hasDocString: Boolean = false, // true if the step carries a """/``` doc string (extra String param)
    )

    data class GeneratedRowClass(
        val name: String,
        val params: List<StepParam>,
        val shouldEmit: Boolean = true, // false for user-defined types that already exist
    )

    /** Which test framework the generated `*GherkinTest` class targets. */
    enum class TestRunner(val optionValue: String) {
        /** Kotest `FreeSpec` — the default; JVM, JS and native targets. */
        KOTEST("kotest"),

        /** JUnit 4 `@RunWith` class — Android instrumentation and other JUnit-4-only runtimes. */
        JUNIT4("junit4"),

        /** One `kotlin.test` `@Test` per scenario — Kotlin/Native targets (iOS simulator, macOS, Linux). */
        KOTLIN_TEST("kotlin-test"),
        ;

        companion object {
            /** Parses the `behave.runner` processor option; `null`/blank → [KOTEST]. */
            fun parse(value: String?): TestRunner? = when (value?.trim()?.lowercase()) {
                null, "" -> KOTEST
                else -> entries.firstOrNull { it.optionValue == value.trim().lowercase() }
            }
        }
    }

    data class GeneratedInterface(
        val packageName: String,
        val interfaceName: String, // e.g. "LoginStepsSpec"
        val implementingClassName: String, // e.g. "LoginSteps"; "LoginStepsImpl" for the generated anchor of an abstract class
        val featurePath: String, // e.g. "features/login.feature"
        val generateTest: Boolean, // when false, skip val + test class generation
        val testRunner: TestRunner = TestRunner.KOTEST, // which *GherkinTest flavour to emit
        // Raw .feature text, embedded into the generated test so it self-registers into
        // FeatureRegistry and loads on every platform — including browser JS and wasmJs, which have
        // no resource access — with no install() boilerplate. Null only when the Kotest flavour was
        // told not to embed (behave.embedFeatures=false): the runtime readResource finds it then.
        val featureText: String? = null,
        val scenarioNames: List<String> = emptyList(), // kotlin-test flavour: one @Test per scenario, in Feature.scenarios order
        val xcTestEntry: Boolean = false, // kotlin-test flavour: also emit the public `<Base>XCTestEntry` a generated Swift XCTest class calls
        // The @BehaveFeature class when it is abstract (step bodies in a shared source set such as
        // `commonTest`): a concrete `implementingClassName : anchorOf(), interfaceName` is emitted
        // in this compilation, so no per-target class has to be written by hand.
        val anchorOf: String? = null,
        val retries: Int = 0, // @Retry(times): extra attempts for a failing scenario; 0 disables
        val hasScenarioRunner: Boolean, // when true, generate per-scenario runner variant
        val hasBeforeScenario: Boolean, // when true, register Before hook delegating to BeforeScenario
        val hasAfterScenario: Boolean, // when true, register After hook delegating to AfterScenario
        val steps: List<GeneratedStep>,
        val rowClasses: List<GeneratedRowClass>,
        // Fully-qualified names of @StepsMixin interfaces whose method signatures match steps
        // in this feature. The generated spec extends them so users don't redeclare bodies.
        val inheritedMixins: List<String> = emptyList(),
        // Generated method names that come from a mixin. Skipped in the abstract block but
        // still routed in the steps {} companion (the inherited method is called instead).
        val inheritedMethodNames: Set<String> = emptyList<String>().toSet(),
        // Method name → fully-qualified @StepsMixin whose body runs. Not in it: a mixin step the
        // class overrides, which is the class's own.
        val bodyInMixin: Map<String, String> = emptyMap(),
    )

    /** One file with everything: the spec (rows, interface, dispatch) and the binding (anchor, steps val, test class). */
    fun render(iface: GeneratedInterface): String = render(iface, spec = true, binding = true)

    /**
     * The target-independent half — row classes and the `*StepsSpec` interface with its
     * `steps { }` companion. Identical for every compilation of a multiplatform module, so the
     * Gradle plugin has one compilation write it into a shared `commonTest` source directory.
     */
    fun renderSharedSpec(iface: GeneratedInterface): String = render(iface, spec = true, binding = false)

    /**
     * The per-compilation half — the anchor of an abstract class, the generated steps `val` and
     * the test class in this compilation's flavour. Empty when there is nothing to emit.
     */
    fun renderBinding(iface: GeneratedInterface): String {
        if (iface.anchorOf == null && !iface.generateTest) return ""
        return render(iface, spec = false, binding = true)
    }

    /** File name of [renderBinding]'s output; the spec keeps the interface's name. */
    fun bindingFileName(iface: GeneratedInterface): String = "${iface.interfaceName}Binding"

    private fun render(iface: GeneratedInterface, spec: Boolean, binding: Boolean): String {
        val fileName = if (spec) iface.interfaceName else bindingFileName(iface)
        val fileBuilder = FileSpec.builder(iface.packageName, fileName)
            .addFileComment("Generated by kotlin-behave KSP — do not edit")
        // The spec's dispatch is emitted with fully-qualified names; only the binding's literal
        // source (hooks, test class) relies on imports.
        if (binding && iface.generateTest) {
            when (iface.testRunner) {
                TestRunner.KOTEST ->
                    fileBuilder
                        .addImport("io.kotest.core.spec.style", "FreeSpec")
                        .addImport("io.mcol.behave.kotest", "gherkin")
                TestRunner.JUNIT4 ->
                    fileBuilder
                        .addImport("org.junit.runner", "RunWith")
                        .addImport("io.mcol.behave.junit4", "GherkinJUnit4Runner", "GherkinJUnit4Test")
                TestRunner.KOTLIN_TEST ->
                    fileBuilder
                        .addImport("kotlin.test", "Test")
                        .addImport("io.mcol.behave.runner", "GherkinScenarioTests")
            }
        }
        if (binding && iface.hasScenarioRunner) {
            fileBuilder.addImport("io.mcol.behave.steps", "ScenarioRunner")
        }
        if (binding && iface.hasBeforeScenario) {
            fileBuilder.addImport("io.mcol.behave.steps", "BeforeScenario")
        }
        if (binding && iface.hasAfterScenario) {
            fileBuilder.addImport("io.mcol.behave.steps", "AfterScenario")
            fileBuilder.addImport("io.mcol.behave.steps", "ScenarioInfo")
        }

        if (spec) {
            // Row classes first (only emit auto-generated ones, not user-defined)
            for (row in iface.rowClasses.filter { it.shouldEmit }) {
                fileBuilder.addType(buildRowClass(row, iface.packageName))
            }
            fileBuilder.addType(buildSpecInterface(iface))
        }

        var fileText = fileBuilder.build().toString()
        if (!binding) return fileText
        fileText += buildAnchor(iface)
        if (!iface.generateTest) return fileText

        // The generated top-level `val` and the Kotest `*GherkinTest` class are appended as
        // exact literal source. Their precise single-line shape (e.g.
        // `val generatedLoginSteps = LoginStepsSpec.steps { LoginSteps() }`) is part of the
        // generator's published contract, so we keep full control of their formatting rather
        // than letting KotlinPoet add an explicit property type and reflow.
        return buildString {
            append(fileText)
            if (!fileText.endsWith("\n")) appendLine()
            appendLine()
            append(buildGeneratedStepsAndTest(iface))
        }
    }

    /** The concrete class of an abstract @BehaveFeature class, or nothing for a concrete one. */
    private fun buildAnchor(iface: GeneratedInterface): String {
        val base = iface.anchorOf ?: return ""
        return buildString {
            appendLine()
            appendLine("/** [$base]'s step bodies bound to this compilation's [${iface.interfaceName}]. */")
            appendLine("class ${iface.implementingClassName} : $base(), ${iface.interfaceName}")
        }
    }

    /** Names the generated test class, steps `val` and XCTest entry: the @BehaveFeature class minus `Steps`. */
    private fun baseNameOf(iface: GeneratedInterface): String = (iface.anchorOf ?: iface.implementingClassName).removeSuffix("Steps")

    private fun buildRowClass(row: GeneratedRowClass, defaultPackage: String): TypeSpec {
        val ctor = FunSpec.constructorBuilder()
        val builder = TypeSpec.classBuilder(row.name).addModifiers(KModifier.DATA)
        for (param in row.params) {
            ctor.addParameter(param.name, anyType(param.typeName, defaultPackage))
            builder.addProperty(
                PropertySpec.builder(param.name, anyType(param.typeName, defaultPackage))
                    .initializer(param.name)
                    .build(),
            )
        }
        return builder.primaryConstructor(ctor.build()).build()
    }

    private fun buildSpecInterface(iface: GeneratedInterface): TypeSpec {
        val builder = TypeSpec.interfaceBuilder(iface.interfaceName)
        for (mixin in iface.inheritedMixins) {
            builder.addSuperinterface(classNameOf(mixin, iface.packageName))
        }

        for (step in iface.steps) {
            if (step.methodName in iface.inheritedMethodNames) continue
            builder.addFunction(buildStepSignature(step, iface.packageName))
        }

        builder.addType(buildCompanion(iface))
        return builder.build()
    }

    /** Fully-qualified name of the generated spec interface (so KotlinPoet doesn't self-import it). */
    private fun specFqn(iface: GeneratedInterface): String {
        if (iface.packageName.isEmpty()) return iface.interfaceName
        return "${iface.packageName}.${iface.interfaceName}"
    }

    private fun buildStepSignature(step: GeneratedStep, defaultPackage: String): FunSpec {
        val skippedIndices = consumedConverterIndices(step)
        val fn = FunSpec.builder(step.methodName)
            .addModifiers(KModifier.SUSPEND, KModifier.ABSTRACT)
            .addKdoc("%L %L", step.originalKeyword, step.originalText)
        step.params.forEachIndexed { idx, param ->
            if (idx in skippedIndices) return@forEachIndexed
            val paramType = step.typeConversions[idx] ?: step.typeConverters[idx]?.returnType ?: param.typeName
            fn.addParameter(param.name, anyType(paramType, defaultPackage))
        }
        if (step.hasDocString) fn.addParameter("docString", anyType("String", defaultPackage))
        return fn.build()
    }

    private fun buildCompanion(iface: GeneratedInterface): TypeSpec {
        val specFqn = specFqn(iface)
        val factoryFn = FunSpec.builder("steps")
            .addParameter("factory", anyType("() -> $specFqn", iface.packageName))
            .returns(anyType("io.mcol.behave.steps.StepDefinitions<$specFqn>", iface.packageName))
            .addCode(buildStepsBody(iface))
            .build()
        return TypeSpec.companionObjectBuilder().addFunction(factoryFn).build()
    }

    /** Body of the companion `steps(factory) { ... }` factory, assembled as literal source. */
    private fun buildStepsBody(iface: GeneratedInterface): CodeBlock {
        val body = StringBuilder()
        body.appendLine("return io.mcol.behave.steps.steps(factory) {")
        for (step in iface.steps) {
            val keyword = declaredKeyword(step, iface)
            val widenedExpr = widenStepExpression(step.stepExpression, step.castParams, step.params)
            // A Kotlin string literal: the matcher's escapes (`4\.6`) need their backslash doubled, or the build fails
            // with "Unsupported escape sequence" — and a `$` must not start a template.
            val expr = widenedExpr.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$")
            if (step.params.isEmpty() && !step.hasDocString) {
                body.appendLine("    $keyword(\"$expr\") { ctx.${step.methodName}() }")
            } else if (step.params.isEmpty()) {
                body.appendLine("    $keyword(\"$expr\") { params -> ctx.${step.methodName}(params.docString ?: \"\") }")
            } else {
                renderStepCall(body, step, iface.rowClasses, keyword, expr)
            }
        }
        body.appendLine("}")
        // Emit as a single literal block; KotlinPoet must not reflow or escape it.
        return CodeBlock.of("%L", body.toString())
    }

    /** `step("iOpen(string: String)").When`: the registering call, with what the table says about the step. */
    private fun declaredKeyword(step: GeneratedStep, iface: GeneratedInterface): String {
        val skippedIndices = consumedConverterIndices(step)
        val parameters = step.params.mapIndexedNotNull { idx, param ->
            val type = step.typeConversions[idx] ?: step.typeConverters[idx]?.returnType ?: param.typeName
            StepSignature.Parameter(param.name, type.replace(PACKAGE_OF_A_TYPE, "")).takeIf { idx !in skippedIndices }
        }
        val docString = listOfNotNull(StepSignature.Parameter("docString", "String").takeIf { step.hasDocString })
        val signature = escapeStringLiteral(StepSignature.render(step.methodName, parameters + docString))
        val mixin = iface.bodyInMixin[step.methodName]?.let { ", $it::class" }.orEmpty()
        return "step(\"$signature\"$mixin).${step.originalKeyword}"
    }

    private val PACKAGE_OF_A_TYPE = Regex("""(\w+\.)+(?=\w)""")

    /** One table of an index: the @BehaveFeature class (or its generated anchor), its spec and its generated definitions. */
    data class IndexedTable(val stepsClass: String, val spec: String, val definitions: String)

    fun indexedTableOf(iface: GeneratedInterface): IndexedTable {
        val prefix = if (iface.packageName.isEmpty()) "" else "${iface.packageName}."
        val stepsClass = prefix + iface.implementingClassName
        // A class whose runner is written by hand has no generated definitions; its table is made from the spec.
        val definitions = if (iface.generateTest) "${prefix}generated${baseNameOf(iface)}Steps" else "${specFqn(iface)}.steps { $stepsClass() }"
        return IndexedTable(stepsClass, specFqn(iface), definitions)
    }

    /** The object with every table that a `@StepIndex` class asks for. */
    fun renderIndex(packageName: String, objectName: String, tables: List<IndexedTable>): String = buildString {
        appendLine("// Generated by kotlin-behave KSP — do not edit")
        if (packageName.isNotEmpty()) appendLine("package $packageName\n")
        appendLine("import io.mcol.behave.steps.StepTable\n")
        appendLine("/** The step tables of all @BehaveFeature classes of this compilation. */")
        appendLine("public object $objectName {")
        // In parts: a JVM method has a size limit that some hundred features in one list would come near.
        val parts = tables.chunked(TABLES_PER_FUNCTION)
        appendLine("    public val tables: List<StepTable<*>> = listOf<List<StepTable<*>>>(${parts.indices.joinToString { "part$it()" }}).flatten()")
        parts.forEachIndexed { index, part ->
            appendLine("\n    private fun part$index(): List<StepTable<*>> = listOf(")
            part.forEach { appendLine("        StepTable(${it.stepsClass}::class, ${it.spec}::class) { ${it.definitions} },") }
            appendLine("    )")
        }
        appendLine("}")
    }

    private const val TABLES_PER_FUNCTION = 100

    /**
     * Emit the generated top-level `val` (the step-definitions instance) and the Kotest
     * `*GherkinTest` class as literal source. Only called when `generateTest` is true.
     */
    private fun buildGeneratedStepsAndTest(iface: GeneratedInterface): String {
        val baseName = baseNameOf(iface)
        val stepsVarName = "generated${baseName}Steps"
        val out = StringBuilder()

        // Generated step definitions instance
        val hasHooks = iface.hasBeforeScenario || iface.hasAfterScenario
        if (hasHooks) {
            out.appendLine("val $stepsVarName = ${iface.interfaceName}.steps { ${iface.implementingClassName}() }.also { defs ->")
            if (iface.hasBeforeScenario) {
                out.appendLine("    defs.stepBuilder.Before { ctx -> (ctx as BeforeScenario).beforeScenario() }")
            }
            if (iface.hasAfterScenario) {
                out.appendLine("    defs.stepBuilder.After { info: ScenarioInfo, ctx -> (ctx as AfterScenario).afterScenario(info) }")
            }
            out.appendLine("}")
        } else {
            out.appendLine("val $stepsVarName = ${iface.interfaceName}.steps { ${iface.implementingClassName}() }")
        }
        out.appendLine()

        val testClassName = "${baseName}GherkinTest"
        val escapedPath = iface.featurePath.replace("\"", "\\\"")
        when (iface.testRunner) {
            TestRunner.KOTEST -> appendKotestTest(out, iface, testClassName, stepsVarName, escapedPath)
            TestRunner.JUNIT4 -> appendJUnit4Test(out, iface, testClassName, stepsVarName, escapedPath, baseName)
            TestRunner.KOTLIN_TEST -> appendKotlinTestTest(out, iface, testClassName, stepsVarName, escapedPath, baseName)
        }
        return out.toString()
    }

    /**
     * Kotest `FreeSpec` flavour — one `gherkin(...)` call, per-scenario runner when the class asks
     * for it. Unless embedding is switched off the spec registers the feature source in
     * `FeatureRegistry` first, so `loadFeature` never touches the file system — a browser or wasm
     * test has no classpath and no working directory, and a module may compile one generated test
     * for every target (`behave { shareAcrossTargets }`).
     */
    private fun appendKotestTest(
        out: StringBuilder,
        iface: GeneratedInterface,
        testClassName: String,
        stepsVarName: String,
        escapedPath: String,
    ) {
        val retriesArg = if (iface.retries > 0) ", retries = ${iface.retries}" else ""
        out.appendLine("class $testClassName : FreeSpec({")
        iface.featureText?.let { text ->
            out.appendLine("    io.mcol.behave.runner.FeatureRegistry.register(\"$escapedPath\", \"${escapeStringLiteral(text)}\")")
        }
        if (iface.hasScenarioRunner) {
            out.appendLine("    gherkin(\"$escapedPath\", $stepsVarName$retriesArg) { ctx, run ->")
            out.appendLine("        (ctx as ScenarioRunner).runScenario(ctx, run)")
            out.appendLine("    }")
        } else {
            out.appendLine("    gherkin(\"$escapedPath\", $stepsVarName$retriesArg)")
        }
        out.appendLine("})")
    }

    /**
     * JUnit 4 flavour — a `@RunWith(GherkinJUnit4Runner::class)` subclass of `GherkinJUnit4Test`.
     * The feature source is embedded as a file-private string so the runner resolves it through
     * `FeatureRegistry` instead of the classpath, which an instrumented test APK does not offer.
     */
    private fun appendJUnit4Test(
        out: StringBuilder,
        iface: GeneratedInterface,
        testClassName: String,
        stepsVarName: String,
        escapedPath: String,
        baseName: String,
    ) {
        val featureTextVar = featureTextVarName(baseName)
        iface.featureText?.let { appendFeatureTextVal(out, featureTextVar, it) }
        out.appendLine("@RunWith(GherkinJUnit4Runner::class)")
        out.appendLine("class $testClassName : GherkinJUnit4Test<${iface.interfaceName}>(")
        out.appendLine("    path = \"$escapedPath\",")
        out.appendLine("    steps = $stepsVarName,")
        if (iface.retries > 0) out.appendLine("    retries = ${iface.retries},")
        if (iface.featureText != null) out.appendLine("    featureText = $featureTextVar,")
        if (iface.hasScenarioRunner) {
            out.appendLine("    runScenario = { ctx, run -> (ctx as ScenarioRunner).runScenario(ctx, run) },")
        }
        out.appendLine(")")
    }

    /**
     * kotlin.test flavour — a `GherkinScenarioTests` holder plus a class with one `@Test` per
     * scenario, each running its scenario by index. The feature source is always embedded: a
     * Kotlin/Native test binary has no classpath and no reliable working directory.
     */
    private fun appendKotlinTestTest(
        out: StringBuilder,
        iface: GeneratedInterface,
        testClassName: String,
        stepsVarName: String,
        escapedPath: String,
        baseName: String,
    ) {
        val featureTextVar = featureTextVarName(baseName)
        iface.featureText?.let { appendFeatureTextVal(out, featureTextVar, it) }
        val scenariosVar = "${baseName.replaceFirstChar { it.lowercase() }}Scenarios"
        // `internal`, not `private`: a hand-written entry point in the same module (e.g. one an
        // XCTest bundle calls into) can drive the same scenarios without the @Test wrapper.
        out.appendLine("internal val $scenariosVar = GherkinScenarioTests(")
        out.appendLine("    path = \"$escapedPath\",")
        out.appendLine("    steps = $stepsVarName,")
        if (iface.retries > 0) out.appendLine("    retries = ${iface.retries},")
        if (iface.featureText != null) out.appendLine("    featureText = $featureTextVar,")
        if (iface.hasScenarioRunner) {
            out.appendLine("    runScenario = { ctx, run -> (ctx as ScenarioRunner).runScenario(ctx, run) },")
        }
        out.appendLine(")")
        out.appendLine()
        // `internal`: the test functions carry backticked scenario names with spaces, which are
        // fine for kotlin.test but not for the Objective-C header of a framework built from the
        // test compilation (e.g. for an XCUITest bundle) — public declarations are exported.
        out.appendLine("internal class $testClassName {")
        val usedNames = mutableSetOf<String>()
        iface.scenarioNames.forEachIndexed { index, name ->
            val methodName = testMethodName(name, usedNames)
            if (index > 0) out.appendLine()
            out.appendLine("    @Test")
            out.appendLine("    fun `$methodName`() = $scenariosVar.runScenarioBlocking($index, \"${escapeStringLiteral(name)}\")")
        }
        out.appendLine("}")
        if (iface.xcTestEntry) {
            out.appendLine()
            out.appendLine("/** What the generated `${baseName}GherkinTests.swift` calls: exported to Swift by a framework built from this compilation. */")
            out.appendLine("object ${baseName}XCTestEntry {")
            out.appendLine("    fun scenarioNames(): List<String> = $scenariosVar.feature.scenarios.map { it.name }")
            out.appendLine()
            out.appendLine("    @kotlin.Throws(Throwable::class)")
            out.appendLine("    fun runScenario(index: Int) {")
            out.appendLine("        $scenariosVar.runScenarioBlocking(index, $scenariosVar.feature.scenarios[index].name)")
            out.appendLine("    }")
            out.appendLine("}")
        }
    }

    /**
     * The Swift side of an XCUITest run: one `XCTestCase` per feature with one `test` method per
     * scenario, each handed to the Kotlin `<Base>XCTestEntry` of the same feature. The consumer
     * provides `BehaveXCTestSetup.setUp(_:)` in the test target (driver installation).
     */
    fun renderSwiftXCTest(iface: GeneratedInterface, module: String): String {
        val baseName = baseNameOf(iface)
        val out = StringBuilder()
        out.appendLine("// Generated by kotlin-behave KSP — do not edit")
        out.appendLine("import XCTest")
        out.appendLine("import $module")
        out.appendLine()
        out.appendLine("/// One XCTest per scenario of `${iface.featurePath}`; the scenarios themselves run in Kotlin")
        out.appendLine("/// (`${baseName}XCTestEntry`). `BehaveXCTestSetup.setUp(_:)` — yours, in this test target — installs")
        out.appendLine("/// whatever the Kotlin steps drive the app through.")
        out.appendLine("final class ${baseName}GherkinTests: XCTestCase {")
        out.appendLine()
        out.appendLine("    override func setUpWithError() throws {")
        out.appendLine("        continueAfterFailure = false")
        out.appendLine("        try BehaveXCTestSetup.setUp(self)")
        out.appendLine("    }")
        val used = mutableSetOf<String>()
        iface.scenarioNames.forEachIndexed { index, name ->
            out.appendLine()
            out.appendLine("    /// Scenario: ${name.replace("\n", " ")}")
            out.appendLine("    func ${swiftTestName(index, name, used)}() throws {")
            out.appendLine("        try ${baseName}XCTestEntry.shared.runScenario(index: $index)")
            out.appendLine("    }")
        }
        out.appendLine("}")
        return out.toString()
    }

    /** See [ScenarioTestNames.swiftTestName]; kept as the generator's entry point. */
    internal fun swiftTestName(index: Int, scenarioName: String, used: MutableSet<String>): String = ScenarioTestNames.swiftTestName(index, scenarioName, used)

    /** See [ScenarioTestNames.kotlinTestMethodName]; kept as the generator's entry point. */
    internal fun testMethodName(scenarioName: String, used: MutableSet<String>): String = ScenarioTestNames.kotlinTestMethodName(scenarioName, used)

    private fun featureTextVarName(baseName: String): String = "${baseName.replaceFirstChar { it.lowercase() }}FeatureText"

    /** The feature source as a file-private `String`, one literal per line, quotes and dollars escaped. */
    private fun appendFeatureTextVal(out: StringBuilder, featureTextVar: String, text: String) {
        out.appendLine("private val $featureTextVar: String =")
        val lines = text.lines()
        lines.forEachIndexed { index, line ->
            val newline = if (index < lines.lastIndex) "\\n" else ""
            val joiner = if (index < lines.lastIndex) " +" else ""
            out.appendLine("    \"${escapeStringLiteral(line)}$newline\"$joiner")
        }
        out.appendLine()
    }

    /** Escapes [raw] for a regular (non-raw) Kotlin string literal. */
    internal fun escapeStringLiteral(raw: String): String = buildString {
        for (ch in raw) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '$' -> append("\\$")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch < ' ') append("\\u" + ch.code.toString(16).padStart(4, '0')) else append(ch)
            }
        }
    }

    private fun consumedConverterIndices(step: GeneratedStep): Set<Int> {
        val skipped = mutableSetOf<Int>()
        for ((idx, converter) in step.typeConverters) {
            if (converter.paramCount > 1) {
                for (i in 1 until converter.paramCount) skipped.add(idx + i)
            }
        }
        return skipped
    }

    private fun renderStepCall(
        out: StringBuilder,
        step: GeneratedStep,
        rowClasses: List<GeneratedRowClass>,
        keyword: String,
        expr: String,
    ) {
        // A doc string becomes a trailing `params.docString ?: ""` argument on every call site.
        val docArg = if (step.hasDocString) ", params.docString ?: \"\"" else ""

        // Check if this step has a DataTable (List<...> param)
        val listParam = step.params.firstOrNull { it.typeName.startsWith("List<") }
        val inlineParams = step.params.filter { it !== listParam }

        if (listParam != null) {
            // DataTable mapping step
            val rowClass = rowClasses.firstOrNull { it.name == listParam.typeName.removePrefix("List<").removeSuffix(">") }
            out.appendLine("    $keyword(\"$expr\") { params ->")
            if (rowClass != null) {
                out.appendLine("        val rows = params.dataTable!!.rows.map { row ->")
                out.appendLine("            ${rowClass.name}(")
                val assignments =
                    rowClass.params.joinToString(",\n") { p ->
                        val accessor =
                            when (p.typeName) {
                                "String" -> "row[\"${p.name}\"] ?: \"\""
                                "Int" -> "row[\"${p.name}\"]?.toIntOrNull() ?: 0"
                                "Long" -> "row[\"${p.name}\"]?.toLongOrNull() ?: 0L"
                                "Double" -> "row[\"${p.name}\"]?.toDoubleOrNull() ?: 0.0"
                                "Boolean" -> "row[\"${p.name}\"]?.toBooleanStrictOrNull() ?: false"
                                else -> "TODO(\"map row[\\\"${p.name}\\\"] to ${p.typeName}\")"
                            }
                        "                ${p.name} = $accessor"
                    }
                out.appendLine(assignments)
                out.appendLine("            )")
                out.appendLine("        }")
                out.append("        ctx.${step.methodName}(")
                if (inlineParams.isNotEmpty()) {
                    out.append(inlineParams.mapIndexed { i, p -> "params[$i] as ${p.typeName}" }.joinToString(", "))
                    out.append(", rows")
                } else {
                    out.append("rows")
                }
                out.appendLine("$docArg)")
            } else {
                // List<T> with no field info — fall back to raw DataTable rows
                out.append("        ctx.${step.methodName}(")
                if (inlineParams.isNotEmpty()) {
                    out.append(inlineParams.mapIndexed { i, p -> "params[$i] as ${p.typeName}" }.joinToString(", "))
                    out.append(", ")
                }
                out.appendLine("params.dataTable!!.rows as ${listParam.typeName}$docArg)")
            }
            out.appendLine("    }")
        } else {
            // Inline params only — use indexed access for unlimited parameters
            out.appendLine("    $keyword(\"$expr\") { params ->")
            // Track which param indices are consumed by multi-param converters
            val consumedIndices = consumedConverterIndices(step)

            step.params.forEachIndexed { i, p ->
                if (i in consumedIndices) return@forEachIndexed // Skip consumed parameters

                val narrowType = step.castParams[i]
                val widening = if (narrowType != null) wideningMap[narrowType] else null
                val destructType = widening?.second ?: p.typeName
                val conversion = step.typeConversions[i]
                val converter = step.typeConverters[i]

                if (converter != null) {
                    // Always call via the fully qualified name as a regular function — works
                    // both for non-extension `fun convert(s: String)` and extension
                    // `fun String.convert()` (Kotlin allows extension fns to be called
                    // with the receiver as the first argument when accessed by FQN).
                    // The old extension-style `(params[i] as String).convert()` broke for
                    // non-extension converters because it implied a `String.convert()` ext fn.
                    val converterParams = (0 until converter.paramCount).joinToString(", ") { idx ->
                        "params[${i + idx}] as ${step.params.getOrNull(i + idx)?.typeName ?: "String"}"
                    }
                    out.appendLine("        val p${i + 1} = ${converter.qualifiedName}($converterParams)")
                } else if (conversion != null) {
                    val builtin = builtinScalarConversions[conversion]
                    if (builtin != null) {
                        // Built-in type (e.g. kotlin.time.Duration) — no hand-written @TypeConverter needed.
                        out.appendLine("        val p${i + 1} = ${builtin("(params[$i] as String)")}")
                    } else {
                        // Otherwise an enum: resolve case-insensitively via the shared validator so a
                        // bad value throws the same friendly message the KSP processor predicts.
                        val enumSimple = conversion.substringAfterLast('.')
                        val toEnum = "io.mcol.behave.gherkin.ValueValidation.toEnum"
                        out.appendLine(
                            "        val p${i + 1} = $toEnum(params[$i] as String, $conversion.values(), \"$enumSimple\")",
                        )
                    }
                } else {
                    out.appendLine("        val p${i + 1} = params[$i] as $destructType")
                }
            }
            val args =
                step.params
                    .mapIndexed { i, _ ->
                        if (i in consumedIndices) {
                            null
                        } else {
                            val narrowType = step.castParams[i]
                            val widening = if (narrowType != null) wideningMap[narrowType] else null
                            if (widening != null) {
                                widening.third.replace("\$p", "p${i + 1}")
                            } else {
                                "p${i + 1}"
                            }
                        }
                    }.filterNotNull().joinToString(", ")
            val finalArgs = when {
                !step.hasDocString -> args
                args.isEmpty() -> "params.docString ?: \"\""
                else -> "$args$docArg"
            }
            out.appendLine("        ctx.${step.methodName}($finalArgs)")
            out.appendLine("    }")
        }
    }

    /**
     * Widen placeholders in the step expression for parameters annotated with @BehaveCast.
     * E.g., if param 0 has castParams[0] = "Int", replace the first {int} with {double}.
     */
    internal fun widenStepExpression(
        expr: String,
        castParams: Map<Int, String>,
        params: List<StepParam>,
    ): String {
        if (castParams.isEmpty()) return expr

        // Find all {placeholder} occurrences in order, the anonymous {} included
        val placeholderRegex = Regex("\\{([^}]*)}")
        val matches = placeholderRegex.findAll(expr).toList()

        var result = expr
        // Process in reverse order to preserve indices
        var placeholderIdx = matches.size - 1
        for (match in matches.reversed()) {
            if (placeholderIdx in castParams) {
                val narrowType = castParams[placeholderIdx]!!
                val widening = wideningMap[narrowType]
                if (widening != null) {
                    val widerPlaceholder = widening.first
                    result = result.substring(0, match.range.first) +
                        "{$widerPlaceholder}" +
                        result.substring(match.range.last + 1)
                }
            }
            placeholderIdx--
        }

        return result
    }

    /** See [StepExpressions.escape]; kept, like the three below, as the generator's entry point. */
    fun escapeStepExpression(text: String): String = StepExpressions.escape(text)

    /** See [StepExpressions.replaceQuoted]. */
    fun replaceQuotedLiterals(text: String): String = StepExpressions.replaceQuoted(text)

    /** See [StepExpressions.replaceNumbers]. */
    fun replaceNumberLiterals(text: String): String = StepExpressions.replaceNumbers(text)

    /** See [StepExpressions.replaceVariables]; without types every variable is a `{word}`. */
    fun replaceOutlineVariables(text: String): String = replaceOutlineVariablesTyped(text, emptyMap())

    /** See [StepExpressions.replaceVariables]. */
    fun replaceOutlineVariablesTyped(text: String, varTypes: Map<String, String>): String = StepExpressions.replaceVariables(text, varTypes)

    /** Built-in placeholder → Kotlin type mapping (shared source of truth). */
    val builtinTypes = io.mcol.behave.gherkin.GherkinTypes.placeholderToKotlin

    /**
     * Built-in `@Type` scalar conversions that need no hand-written `@TypeConverter`. Keyed by the
     * target type's fully-qualified name; the value turns a `String` accessor expression into the
     * conversion call. Anything not listed here (and lacking a `@TypeConverter`) is assumed to be an
     * enum and converted with a case-insensitive `valueOf()`.
     */
    internal val builtinScalarConversions: Map<String, (String) -> String> =
        mapOf(
            "kotlin.time.Duration" to { acc: String -> "io.mcol.behave.gherkin.ValueValidation.toDuration($acc)" },
        )

    /**
     * Widening map for @BehaveCast: narrow type → (wider placeholder, wider Kotlin type, conversion expression).
     * The conversion expression uses `$p` as a placeholder for the parameter variable name.
     */
    internal val wideningMap =
        mapOf(
            "Int" to Triple("double", "Double", "\$p.toInt()"),
            "Long" to Triple("double", "Double", "\$p.toLong()"),
            "Float" to Triple("double", "Double", "\$p.toFloat()"),
        )

    /**
     * Parse a plain-text type expression (the form the rest of the pipeline produces, e.g.
     * "String", "List<io.mcol.Foo>", "() -> Bar", "io.mcol.behave.steps.StepDefinitions<FooSpec>")
     * into a KotlinPoet [TypeName] so that signatures and properties can be modelled structurally.
     */
    private fun anyType(typeName: String, defaultPackage: String): TypeName {
        val trimmed = typeName.trim()

        // Function type: "(A, B) -> R"
        val arrow = trimmed.indexOf("->")
        if (trimmed.startsWith("(") && arrow >= 0) {
            val paramsPart = trimmed.substring(1, trimmed.indexOf(')'))
            val returnPart = trimmed.substring(arrow + 2).trim()
            val paramTypes = splitTopLevel(paramsPart)
                .filter { it.isNotBlank() }
                .map { anyType(it, defaultPackage) }
            return LambdaTypeName.get(
                parameters = paramTypes.toTypedArray(),
                returnType = anyType(returnPart, defaultPackage),
            )
        }

        // Generic type: "Outer<A, B>"
        val lt = trimmed.indexOf('<')
        if (lt >= 0 && trimmed.endsWith(">")) {
            val rawName = trimmed.substring(0, lt)
            val argsPart = trimmed.substring(lt + 1, trimmed.length - 1)
            val args = splitTopLevel(argsPart).map { anyType(it, defaultPackage) }
            return classNameOf(rawName, defaultPackage).parameterizedBy(args)
        }

        return classNameOf(trimmed, defaultPackage)
    }

    /** Split a comma-separated type list, ignoring commas nested inside `<...>`. */
    private fun splitTopLevel(text: String): List<String> {
        val parts = mutableListOf<String>()
        var depth = 0
        val current = StringBuilder()
        for (ch in text) {
            when (ch) {
                '<' -> {
                    depth++
                    current.append(ch)
                }
                '>' -> {
                    depth--
                    current.append(ch)
                }
                ',' -> if (depth == 0) {
                    parts.add(current.toString().trim())
                    current.clear()
                } else {
                    current.append(ch)
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotBlank()) parts.add(current.toString().trim())
        return parts
    }

    /** Bare Kotlin builtin simple names that live in `kotlin` / `kotlin.collections`. */
    private val kotlinBuiltins = mapOf(
        "String" to "kotlin",
        "Int" to "kotlin",
        "Long" to "kotlin",
        "Short" to "kotlin",
        "Byte" to "kotlin",
        "Float" to "kotlin",
        "Double" to "kotlin",
        "Boolean" to "kotlin",
        "Char" to "kotlin",
        "Any" to "kotlin",
        "Unit" to "kotlin",
        "Number" to "kotlin",
        "List" to "kotlin.collections",
        "Map" to "kotlin.collections",
        "Set" to "kotlin.collections",
        "MutableList" to "kotlin.collections",
        "MutableMap" to "kotlin.collections",
        "MutableSet" to "kotlin.collections",
        "Collection" to "kotlin.collections",
    )

    /**
     * Resolve a type-name string into a [ClassName].
     *  - dotted names keep their explicit package;
     *  - bare Kotlin builtins (String, Int, List, …) resolve to `kotlin` / `kotlin.collections`;
     *  - any other bare name (an auto-generated `*Row` class, etc.) is assumed to live in the
     *    file's own [defaultPackage] so KotlinPoet emits it as a same-package reference with no
     *    spurious `import <Name>`.
     */
    private fun classNameOf(qualified: String, defaultPackage: String): ClassName {
        val pkg = qualified.substringBeforeLast('.', "")
        val simple = qualified.substringAfterLast('.')
        if (pkg.isNotEmpty()) return ClassName(pkg, simple)
        kotlinBuiltins[simple]?.let { return ClassName(it, simple) }
        return ClassName(defaultPackage, simple)
    }
}
