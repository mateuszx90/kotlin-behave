package io.mcol.behave.gradle

import com.google.devtools.ksp.gradle.KspAATask
import com.google.devtools.ksp.gradle.KspExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.KotlinSourceSetTree
import org.jetbrains.kotlin.gradle.plugin.KotlinTarget
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinAndroidTarget

/**
 * Convention plugin that collapses the whole kotlin-behave consumer setup into a single
 * `plugins { id("io.mcol.kotlin-behave") }`.
 *
 * It applies KSP, wires the `:core` / `:kotest` / `:annotations` / `:ksp` artifacts plus the
 * kotest engine + JUnit 5 runner, sets the `behave.featureDir` and `behave.projectDir` KSP
 * args, registers the feature directory as a KSP task input, and switches the test tasks to
 * the JUnit Platform.
 *
 * Two module shapes are supported:
 * - **Kotlin/JVM** — the plugin applies `org.jetbrains.kotlin.jvm` itself and wires the
 *   `test` source set (`testImplementation` / `kspTest`).
 * - **Kotlin Multiplatform** — apply `org.jetbrains.kotlin.multiplatform` **before** this
 *   plugin. Steps and features live in `commonTest`; the processor is wired into every
 *   target's test compilation and the JVM/Android test source sets additionally get the
 *   JUnit 5 runner. The ordering matters: listed *above* the multiplatform plugin this one
 *   cannot see it, applies Kotlin/JVM instead, and the build dies on Gradle's
 *   "Cannot add extension with name 'kotlin'".
 *
 * The multiplatform shape runs the scenarios on **every** target, each with its own runner. The
 * sibling `io.mcol.kotlin-behave.multiplatform` ([KotlinBehaveMultiplatformPlugin]) is the lighter
 * choice: KSP on one host target, which alone (or with its output shared) runs the suite. Apply one
 * or the other, never both.
 *
 * Also registers `behaveTest` (cached) and `behaveTestFresh` (forced re-run) — see
 * [configureTestRerunPolicy] and [BehaveExtension.alwaysRerunTests].
 */
public class KotlinBehavePlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val extension = project.extensions.create("behave", BehaveExtension::class.java)

        val multiplatform = project.pluginManager.hasPlugin(KOTLIN_MULTIPLATFORM_ID)
        if (!multiplatform) project.pluginManager.apply("org.jetbrains.kotlin.jvm")
        project.pluginManager.apply("com.google.devtools.ksp")

        if (multiplatform) {
            // Features live in commonTest for a multiplatform module, not the JVM default.
            extension.featureDir = BehaveExtension.DEFAULT_MULTIPLATFORM_FEATURE_DIR
            extension.isFeatureDirUserSet = false
            configureMultiplatform(project, extension)
        } else {
            configureJvm(project, extension)
        }

        project.tasks.withType(Test::class.java).configureEach { useJUnitPlatform() }
        project.configureTestRerunPolicy(extension)
        project.configureBehaveReports()

        val lint = registerLintTask(project, multiplatform)

        project.afterEvaluate {
            val featureDirPath = extension.featureDir
            val ksp = project.extensions.getByType(KspExtension::class.java)
            ksp.arg("behave.featureDir", featureDirPath)
            ksp.arg("behave.projectDir", project.projectDir.absolutePath)
            if (extension.featureSourceSets.isNotEmpty()) {
                ksp.arg(
                    FEATURE_SOURCE_SETS_OPTION,
                    extension.featureSourceSets.entries.joinToString(";") { (path, sourceSets) -> "$path=${sourceSets.joinToString(",")}" },
                )
            }

            val featureDirectory = project.layout.projectDirectory.dir(featureDirPath)
            project.tasks.matching { it.name.startsWith("ksp") }.configureEach {
                inputs.dir(featureDirectory)
            }
            lint.configure { this.featureDir.set(featureDirectory) }

            if (multiplatform) {
                // Features are read from the classpath at run time. A shared `commonTest`
                // resource directory reaches the JVM target's test runtime but NOT an Android
                // unit test's, whose resources come from AGP's own `test` source set — so the
                // directory goes on the test classpath directly, whatever the target.
                project.tasks.withType(Test::class.java).configureEach {
                    classpath = classpath.plus(project.files(featureDirectory))
                }
            }
        }
    }

    /**
     * Plain Kotlin/JVM module: the classic `test` source set wiring.
     *
     * Dependencies are wired EAGERLY (not in afterEvaluate). The KSP Gradle plugin decides whether
     * to enable its task based on whether the `kspTest` configuration has a processor; if we added
     * the processor in afterEvaluate — after KSP has already configured its task — KSP would see an
     * empty config and permanently skip the task (`onlyIf` false / "No providers found in processor
     * classpath"), so a `.feature` change would never regenerate. Versions stay overridable via
     * `behave { … }` because they're read through providers.
     *
     * Everything is on the TEST source set — @BehaveFeature step classes live in `src/test` and KSP
     * (kspTest) generates the `*StepsSpec` + runnable `*GherkinTest` there; `annotations` must be
     * test-visible (not a main `compileOnly`, which KSP can't see when resolving @BehaveFeature);
     * `kotlin-test` is included so step assertions work out of box.
     */
    private fun configureJvm(project: Project, extension: BehaveExtension) {
        val kotlinVersion = project.getKotlinPluginVersion()
        project.addBehaveArtifact("testImplementation", "annotations", extension)
        project.addBehaveArtifact("testImplementation", "core", extension)
        project.addBehaveArtifact("testImplementation", "kotest", extension)
        project.addKotestArtifact("testImplementation", "kotest-framework-engine", extension)
        project.addKotestArtifact("testImplementation", "kotest-runner-junit5", extension)
        project.dependencies.add("testImplementation", "org.jetbrains.kotlin:kotlin-test:$kotlinVersion")
        project.addBehaveArtifact("kspTest", "ksp", extension)

        // Read after evaluation: `behave { junitVintage = true }` is seen only once the build
        // script has run.
        project.afterEvaluate {
            if (extension.junitVintage == true) project.addJunitVintageEngine("testRuntimeOnly")
        }
    }

    /**
     * Kotlin Multiplatform module: step definitions live in `commonTest` so one feature file
     * drives every target. `:annotations` goes in as a regular `implementation` dependency
     * rather than `compileOnly` — `compileOnly` is unsupported in shared multiplatform source
     * sets, and the artifact holds SOURCE-retention annotations only, so nothing of it
     * reaches the runtime anyway.
     */
    private fun configureMultiplatform(project: Project, extension: BehaveExtension) {
        val kotlin = project.extensions.getByType(KotlinMultiplatformExtension::class.java)

        listOf("core", "kotest", "annotations").forEach { project.addBehaveArtifact("commonTestImplementation", it, extension) }
        project.addKotestArtifact("commonTestImplementation", "kotest-framework-engine", extension)
        configureSharedSpec(project, kotlin)

        val processorConfigurations = mutableMapOf<String, String>()
        val jvmTestSourceSets = mutableSetOf<String>()
        val jvmTargetNames = mutableSetOf<String>()
        val nativeTargetNames = mutableSetOf<String>()
        var androidTarget = false
        kotlin.targets.configureEach {
            if (platformType == KotlinPlatformType.common) return@configureEach
            if (platformType == KotlinPlatformType.jvm) jvmTargetNames.add(name)

            val configurationName = kspTestConfigurationName(this)
            processorConfigurations[configurationName] = name
            project.addBehaveArtifact(configurationName, "ksp", extension)

            jvmTestSourceSetName(this)?.let { sourceSetName ->
                jvmTestSourceSets.add(sourceSetName)
                // Kotest specs need a JUnit Platform launcher on JVM-backed targets.
                project.addKotestArtifact("${sourceSetName}Implementation", "kotest-runner-junit5", extension)
            }

            project.passSourceSetName(this)

            if (platformType == KotlinPlatformType.androidJvm) {
                androidTarget = true
                configureAndroidInstrumentedTests(project, extension, this)
            }

            when (platformType) {
                KotlinPlatformType.native -> {
                    nativeTargetNames.add(name)
                    configureNativeTests(project, kotlin, this)
                }
                KotlinPlatformType.js, KotlinPlatformType.wasm -> configureEmbeddedFeatures(project, this)
                else -> Unit
            }
        }

        // A KSP configuration that never materialises would silently generate nothing, and the
        // only symptom would be an "unresolved reference: <Feature>StepsSpec" on that target.
        project.afterEvaluate {
            // Read after evaluation: targets (and with them the source sets above) are
            // configured while the build script is still running, before `behave { }` is seen.
            if (extension.junitVintage != false) {
                jvmTestSourceSets.forEach { project.addJunitVintageEngine("${it}RuntimeOnly") }
            }

            if (extension.composeUiTests && project.pluginManager.hasPlugin(ComposeUiTestWiring.COMPOSE_PLUGIN_ID)) {
                ComposeUiTestWiring.apply(project, jvmTargetNames, androidTarget)
            }

            extension.xcTestSwiftDir?.let { swiftDir ->
                val module = requireNotNull(extension.xcTestModule) {
                    "behave { xcTestModule } is required with xcTestSwiftDir: the framework the generated Swift tests import"
                }
                val absoluteDir = project.layout.projectDirectory.dir(swiftDir).asFile.absolutePath
                nativeTargetNames.forEach { targetName ->
                    val capitalized = targetName.replaceFirstChar { it.uppercase() }
                    project.tasks.withType(KspAATask::class.java)
                        .matching { it.name == "kspTestKotlin$capitalized" }
                        .configureEach {
                            kspConfig.processorOptions.put(XCTEST_SWIFT_DIR_OPTION, absoluteDir)
                            kspConfig.processorOptions.put(XCTEST_MODULE_OPTION, module)
                            kspConfig.processorOptions.put(XCTEST_TAG_OPTION, extension.xcTestTag)
                        }
                }
            }

            // AGP's `test` lifecycle task only knows the Android unit tests; a plain KMP module has
            // no `test` at all (and nothing to do here). Pull every JVM target's test task in, so
            // `./gradlew test` also runs the scenarios hosted on a headless JVM target.
            val jvmTestTasks = jvmTargetNames.map { "${it}Test" }
            if (jvmTestTasks.isNotEmpty()) {
                project.tasks.matching { it.name == "test" }.configureEach { dependsOn(jvmTestTasks) }
            }

            processorConfigurations.forEach { (configurationName, targetName) ->
                if (project.configurations.findByName(configurationName) == null) {
                    project.logger.warn(
                        "kotlin-behave: no '$configurationName' configuration found for target " +
                            "'$targetName' — step interfaces will not be generated for it. Wire the " +
                            "processor by hand: dependencies { add(\"<kspTestConfiguration>\", " +
                            "\"io.mcol.kotlin-behave:ksp:${extension.behaveVersion}\") }",
                    )
                }
            }
        }
    }

    /**
     * The `*StepsSpec` interfaces (with their row classes and `steps { }` dispatch) of the classes
     * in shared source sets are the same for every target, so one compilation writes them once into
     * `build/generated/behave/commonTest/kotlin` — registered as a `commonTest` source directory —
     * and the others only emit their own test class. A class in `commonTest` can then implement
     * its spec directly (`class LoginSteps : LoginStepsSpec`), and the IDE sees the interface where
     * the class is.
     *
     * KSP cannot generate into a shared source set itself: there is no shared test compilation to
     * run it on. The writer is the JVM target's test KSP task when there is one (no SDK, fastest),
     * else the Android unit-test one, else the first target's; every other test KSP task runs after
     * it. The shared directory is also the writer's own input, so its first run after a change is
     * followed by one more up-to-date check; an unchanged spec is not rewritten.
     */
    private fun configureSharedSpec(project: Project, kotlin: KotlinMultiplatformExtension) {
        val sharedDir = project.layout.buildDirectory.dir(SHARED_SPEC_DIR)
        kotlin.sourceSets.named("commonTest").configure { this.kotlin.srcDir(sharedDir) }
        val sharedSourceDirs = project.provider {
            val generated = sharedDir.get().asFile
            kotlin.sourceSets.getByName("commonTest").kotlin.srcDirs
                .filter { it != generated }
                .joinToString(";") { it.absolutePath }
        }
        project.tasks.withType(KspAATask::class.java)
            .matching { isTestKspTask(it.name) }
            .configureEach {
                kspConfig.processorOptions.put(SHARED_SPEC_DIR_OPTION, sharedDir.map { it.asFile.absolutePath })
                kspConfig.processorOptions.put(SHARED_SOURCE_DIRS_OPTION, sharedSourceDirs)
            }
        project.afterEvaluate {
            val writerName = sharedSpecWriterTaskName(kotlin) ?: return@afterEvaluate
            val writer = project.tasks.withType(KspAATask::class.java).matching { it.name == writerName }
            writer.configureEach {
                kspConfig.processorOptions.put(SHARED_SPEC_WRITER_OPTION, "true")
                outputs.dir(sharedDir)
            }
            project.tasks.withType(KspAATask::class.java)
                .matching { isTestKspTask(it.name) && it.name != writerName }
                .configureEach { dependsOn(writer) }
        }
    }

    /** `kspTestKotlin<Target>`, `ksp<Variant>UnitTestKotlin<Target>`, `ksp<Variant>AndroidTestKotlin<Target>` — never a main or metadata compilation. */
    private fun isTestKspTask(name: String): Boolean = name.startsWith("ksp") && name.contains("Test") && name.contains("Kotlin")

    /** The test KSP task that writes the shared specs — see [configureSharedSpec]. */
    private fun sharedSpecWriterTaskName(kotlin: KotlinMultiplatformExtension): String? {
        val targets = kotlin.targets.filter { it.platformType != KotlinPlatformType.common }
        val target = targets.firstOrNull { it.platformType == KotlinPlatformType.jvm }
            ?: targets.firstOrNull { it.platformType == KotlinPlatformType.androidJvm }
            ?: targets.firstOrNull()
            ?: return null
        val capitalized = target.name.replaceFirstChar { it.uppercase() }
        return if (target.platformType == KotlinPlatformType.androidJvm) "kspDebugUnitTestKotlin$capitalized" else "kspTestKotlin$capitalized"
    }

    /**
     * Tells every test KSP task of [target] which source set it compiles (`behave.sourceSet`), so
     * the processor can skip the features `behave { feature(...) }` limits to other source sets.
     * KSP task names carry the compilation: `kspTestKotlin<Target>` for a plain target's tests,
     * `ksp<Variant>UnitTestKotlin<Target>` / `ksp<Variant>AndroidTestKotlin<Target>` for an Android
     * target's unit and instrumented tests; main compilations get nothing.
     */
    private fun Project.passSourceSetName(target: KotlinTarget) {
        val capitalizedTarget = target.name.replaceFirstChar { it.uppercase() }
        tasks.withType(KspAATask::class.java)
            .matching { it.name.endsWith("Kotlin$capitalizedTarget") }
            .configureEach {
                val sourceSet = when {
                    name.contains("AndroidTestKotlin") -> "${target.name}InstrumentedTest"
                    name.contains("UnitTestKotlin") -> "${target.name}UnitTest"
                    name == "kspTestKotlin$capitalizedTarget" -> "${target.name}Test"
                    else -> null
                }
                sourceSet?.let { kspConfig.processorOptions.put(SOURCE_SET_OPTION, it) }
            }
    }

    /**
     * Android instrumented tests run on a device under `AndroidJUnitRunner`, which speaks JUnit 4
     * only — no JUnit Platform, no Kotest. Everything a consumer would otherwise repeat in its
     * build script is wired here:
     *
     * - `androidInstrumentedTest` gets `:core`, `:annotations` and the `:junit4` adapter (not
     *   `:kotest`), plus `androidx.test:runner`, which provides `AndroidJUnitRunner` and the
     *   `InstrumentationRegistry` the report writer reads `additionalTestOutputDir` from.
     * - Its KSP configuration gets the processor, and every instrumented KSP task is told to emit
     *   the JUnit 4 flavour of the `*GherkinTest` class, which also embeds the feature text (a
     *   test APK has no classpath resources to read it from).
     * - The instrumented compilation is moved to the `test` source-set tree, so it sees
     *   `commonTest` — the shared step bodies, fakes and any UI robots — exactly like the unit
     *   tests do. Set as a convention: `androidTarget { instrumentedTestVariant.sourceSetTree.set(…) }`
     *   in the build script still wins.
     * - `android.defaultConfig.testInstrumentationRunner` is set to `AndroidJUnitRunner` when the
     *   build script leaves it unset (AGP's own default is a legacy runner that cannot run JUnit 4).
     *
     * Reports land in the directory AGP passes as `additionalTestOutputDir` and are pulled into
     * `build/outputs/connected_android_test_additional_output/`.
     */
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    private fun configureAndroidInstrumentedTests(
        project: Project,
        extension: BehaveExtension,
        target: KotlinTarget,
    ) {
        project.addBehaveArtifact(ANDROID_INSTRUMENTED_KSP_CONFIGURATION, "ksp", extension)
        val implementation = "${ANDROID_INSTRUMENTED_TEST_SOURCE_SET}Implementation"
        listOf("core", "annotations", "junit4").forEach { project.addBehaveArtifact(implementation, it, extension) }
        project.addDependencyTo(implementation, project.provider { "androidx.test:runner:$ANDROIDX_TEST_RUNNER_VERSION" })
        (target as? KotlinAndroidTarget)
            ?.instrumentedTestVariant
            ?.sourceSetTree
            ?.convention(KotlinSourceSetTree.test)
        project.conventionTestInstrumentationRunner()

        // KSP task names carry the compilation: `kspDebugAndroidTestKotlinAndroid` for the
        // instrumented one, `kspDebugUnitTestKotlinAndroid` for unit tests.
        val capitalizedTarget = target.name.replaceFirstChar { it.uppercase() }
        project.tasks.withType(KspAATask::class.java)
            .matching { it.name.contains("AndroidTestKotlin$capitalizedTarget") }
            .configureEach { kspConfig.processorOptions.put(RUNNER_OPTION, RUNNER_JUNIT4) }
        project.tasks.matching { it.name.startsWith("connected") && it.name.endsWith("AndroidTest") }
            .configureEach { finalizedBy(REPORT_TASK) }
    }

    /**
     * Kotlin/Native (the iOS simulator above all) runs tests with kotlin.test's own runner, which
     * knows nothing of Kotest specs — and the Kotest symbol processor cannot discover a spec that
     * another processor generated in the same round. So the target's test KSP task
     * (`kspTestKotlin<Target>`) emits the `kotlin-test` flavour: one `@Test` per scenario, feature
     * text embedded, reported by `<target>Test` like any other test. `kotlin-test` goes on the
     * target's test source set for the generated `@Test` annotation (KGP picks the version).
     */
    private fun configureNativeTests(project: Project, kotlin: KotlinMultiplatformExtension, target: KotlinTarget) {
        val capitalizedTarget = target.name.replaceFirstChar { it.uppercase() }
        project.tasks.withType(KspAATask::class.java)
            .matching { it.name == "kspTestKotlin$capitalizedTarget" }
            .configureEach { kspConfig.processorOptions.put(RUNNER_OPTION, RUNNER_KOTLIN_TEST) }
        kotlin.sourceSets.matching { it.name == "${target.name}Test" }.configureEach {
            dependencies { implementation(KOTLIN_TEST_DEPENDENCY) }
        }
    }

    /**
     * A JS or Wasm test binary cannot read `.feature` files the way a JVM test reads its
     * classpath, so the generated Kotest class carries the feature source itself: the target's
     * test KSP task (`kspTestKotlin<Target>`) gets `behave.embedFeatures=true`.
     */
    private fun configureEmbeddedFeatures(project: Project, target: KotlinTarget) {
        val capitalizedTarget = target.name.replaceFirstChar { it.uppercase() }
        project.tasks.withType(KspAATask::class.java)
            .matching { it.name == "kspTestKotlin$capitalizedTarget" }
            .configureEach { kspConfig.processorOptions.put(EMBED_FEATURES_OPTION, "true") }
    }

    /**
     * Sets `android.defaultConfig.testInstrumentationRunner` to [ANDROID_JUNIT_RUNNER] unless the
     * build script already chose one. Done through reflection on the `android` extension so the
     * plugin compiles against no particular Android Gradle Plugin version (the DSL's generic
     * signatures change between releases) and needs no `google()` repository of its own. Runs
     * at apply time, before AGP locks the DSL in its `afterEvaluate`; an `android { }` block in
     * the build script evaluates later and overrides it.
     */
    private fun Project.conventionTestInstrumentationRunner() {
        val android = extensions.findByName("android") ?: return
        runCatching {
            val defaultConfig = android.javaClass.getMethod("getDefaultConfig").invoke(android)
            val current = defaultConfig.javaClass.getMethod("getTestInstrumentationRunner").invoke(defaultConfig)
            if (current == null) {
                defaultConfig.javaClass
                    .getMethod("setTestInstrumentationRunner", String::class.java)
                    .invoke(defaultConfig, ANDROID_JUNIT_RUNNER)
            }
        }.onFailure {
            logger.info("kotlin-behave: could not set testInstrumentationRunner on the android extension: $it")
        }
    }

    /**
     * KSP names its configurations after source sets, not compilations: an Android target's
     * unit tests read from `kspAndroidTest` (the instrumented ones from
     * `kspAndroidAndroidTest`), every other target from `ksp<Target>Test`.
     */
    private fun kspTestConfigurationName(target: KotlinTarget): String = when (target.platformType) {
        KotlinPlatformType.androidJvm -> "kspAndroidTest"
        else -> "ksp${target.name.replaceFirstChar { it.uppercase() }}Test"
    }

    /** The test source set compiling to JVM bytecode, or `null` for non-JVM targets. */
    private fun jvmTestSourceSetName(target: KotlinTarget): String? = when (target.platformType) {
        KotlinPlatformType.androidJvm -> "androidUnitTest"
        KotlinPlatformType.jvm -> "${target.name}Test"
        else -> null
    }

    private fun registerLintTask(project: Project, multiplatform: Boolean) = project.tasks.register("behaveLint", BehaveLintTask::class.java) {
        group = "verification"
        description = "Parses every .feature (failing on unparseable ones) and reports dead step definitions."

        reportFile.convention(
            project.layout.buildDirectory.file("reports/behave/lint-report.txt"),
        )

        featureDir.convention(
            project.layout.projectDirectory.dir(BehaveExtension.DEFAULT_FEATURE_DIR),
        )

        stepSources.from(
            project.layout.projectDirectory.dir("src/test/kotlin"),
            project.layout.projectDirectory.dir("src/commonTest/kotlin"),
        )

        if (multiplatform) {
            // A hand-written per-target @BehaveFeature class (androidUnitTest, jvmTest, ...) may
            // carry step bodies too, next to the abstract commonTest ones — scan them all or the
            // lint task reports those steps as dead.
            stepSources.from(
                project.fileTree(project.layout.projectDirectory.dir("src")) {
                    include("*Test/kotlin/**/*.kt", "*UnitTest/kotlin/**/*.kt")
                },
            )
        }
    }

    internal companion object {
        /** KSP option selecting the generated test flavour (`CodeGenerator.TestRunner`). */
        const val RUNNER_OPTION: String = "behave.runner"

        /** The test source set a KSP task compiles; see [passSourceSetName]. */
        const val SOURCE_SET_OPTION: String = "behave.sourceSet"

        /** `behave { feature(...) }`, serialised as `path=sourceSet,sourceSet;...`. */
        const val FEATURE_SOURCE_SETS_OPTION: String = "behave.featureSourceSets"
        const val RUNNER_JUNIT4: String = "junit4"
        const val RUNNER_KOTLIN_TEST: String = "kotlin-test"

        /** Unversioned on purpose: the Kotlin Gradle plugin aligns `kotlin-test` with the Kotlin version. */
        const val KOTLIN_TEST_DEPENDENCY: String = "org.jetbrains.kotlin:kotlin-test"

        /** KSP options of the XCTest companion of the kotlin-test flavour (see `BehaveExtension.xcTestSwiftDir`). */
        const val XCTEST_SWIFT_DIR_OPTION: String = "behave.xctest.swiftDir"
        const val XCTEST_MODULE_OPTION: String = "behave.xctest.module"
        const val XCTEST_TAG_OPTION: String = "behave.xctest.tag"

        /** KSP option embedding the feature source into the generated Kotest class (JS / Wasm targets). */
        const val EMBED_FEATURES_OPTION: String = "behave.embedFeatures"

        /** Where the shared `*StepsSpec` interfaces of a multiplatform module go, under `build/` — see [configureSharedSpec]. */
        const val SHARED_SPEC_DIR: String = "generated/behave/commonTest/kotlin"
        const val SHARED_SPEC_DIR_OPTION: String = "behave.sharedSpecDir"
        const val SHARED_SPEC_WRITER_OPTION: String = "behave.sharedSpecWriter"
        const val SHARED_SOURCE_DIRS_OPTION: String = "behave.sharedSourceDirs"

        /** KSP configuration of an Android target's instrumented tests. */
        const val ANDROID_INSTRUMENTED_KSP_CONFIGURATION: String = "kspAndroidAndroidTest"
        const val ANDROID_INSTRUMENTED_TEST_SOURCE_SET: String = "androidInstrumentedTest"

        /** `androidx.test:runner` — `AndroidJUnitRunner` and `InstrumentationRegistry` for the device run. */
        const val ANDROIDX_TEST_RUNNER_VERSION: String = "1.7.0"
        const val ANDROID_JUNIT_RUNNER: String = "androidx.test.runner.AndroidJUnitRunner"

        private const val KOTLIN_MULTIPLATFORM_ID = "org.jetbrains.kotlin.multiplatform"
    }
}
