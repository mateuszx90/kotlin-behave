package io.mcol.behave.gradle

import com.google.devtools.ksp.gradle.KspExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion

/**
 * Convention plugin that collapses the whole kotlin-behave setup for a **Kotlin Multiplatform**
 * module into a single `plugins { id("io.mcol.kotlin-behave.multiplatform") }`.
 *
 * Unlike the JVM [KotlinBehavePlugin] (which applies Kotlin/JVM and can't attach to a KMP module),
 * this plugin reacts to the consumer's own `org.jetbrains.kotlin.multiplatform` application and wires:
 *
 *  - the KSP and kotest (multiplatform) compiler plugins;
 *  - `commonTest` dependencies: behave annotations/core/kotest, the kotest engine, and `kotlin-test`,
 *    so the generated FreeSpec compiles for every target;
 *  - the host target's test dependency on `kotest-runner-junit5` (the JUnit-platform executor);
 *  - the KSP processor on the host target's test compilation (`ksp<Host>Test`);
 *  - the `behave.featureDir` / `behave.projectDir` KSP args;
 *  - **cross-target sharing**: KSP runs once on the host target and its generated `*StepsSpec` /
 *    `*GherkinTest` (ordinary common Kotlin) are added to `commonTest` and removed from the host
 *    test source set (which already inherits `commonTest`) so every target compiles them once;
 *  - a `dependsOn` from every target's test compile/link/ksp task to the host KSP task, plus the
 *    feature dir as a KSP input so a `.feature` edit re-runs generation;
 *  - `useJUnitPlatform()` on the host `Test` task;
 *  - `behaveTest` (cached) and `behaveTestFresh` (forced re-run) entry points — see
 *    [configureTestRerunPolicy]. Consumers no longer need `outputs.upToDateWhen { false }`: the
 *    feature dir is a declared KSP input, so a `.feature` edit regenerates and re-runs by itself.
 *
 * To run the scenarios on every target with that target's own runner (JUnit 4 on an Android device,
 * kotlin.test on the iOS simulator), apply `io.mcol.kotlin-behave` instead — see [KotlinBehavePlugin].
 *
 * Tune via the shared `behave { }` extension — notably [BehaveExtension.kspHostTarget] (default
 * `"jvm"`; set `"desktop"` for Compose Multiplatform modules) and [BehaveExtension.featureDir].
 * When overriding `kspHostTarget`, put the `behave { }` block **before** the `kotlin { }` block so
 * the host-target dependencies are wired onto the right source sets as they are created.
 */
public class KotlinBehaveMultiplatformPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val extension = project.extensions.create("behave", BehaveExtension::class.java).apply {
            // Features live in commonTest for a multiplatform module, not the JVM default.
            featureDir = BehaveExtension.DEFAULT_MULTIPLATFORM_FEATURE_DIR
            // This is the plugin's own default, not a consumer choice — non-sharing mode may still
            // re-default it to the host test source set below.
            isFeatureDirUserSet = false
        }

        project.pluginManager.apply("com.google.devtools.ksp")
        // The kotest Gradle plugin wires the kotest engine into EVERY target's test task (js, wasmJs,
        // native, …), not just JVM/JUnit5 — this is what lets the generated FreeSpec run multiplatform.
        project.pluginManager.apply("io.kotest")

        val kotlinVersion = project.getKotlinPluginVersion()

        // The `ksp<Host>Test` configuration name, resolved from the FINAL `kspHostTarget`.
        fun kspConfig() = "ksp${extension.kspHostTarget.replaceFirstChar { it.uppercase() }}Test"

        // KSP processor on the host test compilation. Two constraints pull in opposite directions:
        //
        //  1. The dependency must be DECLARED at configuration time. Adding a processor in
        //     afterEvaluate — after KSP has configured its task — makes KSP see an empty processor
        //     classpath and permanently skip generation (`onlyIf` false), so a `.feature` change
        //     never regenerates.
        //  2. Which configuration is the host one can only be known AFTER the consumer's `behave { }`
        //     block has run. `kspDesktopTest` and friends are already realized by the time this
        //     plugin applies KSP (the KMP targets come from convention plugins applied before us), so
        //     a `configurations.matching { it.name == kspConfig() }` predicate would be evaluated
        //     eagerly against the DEFAULT host ("jvm"), never match `kspDesktopTest`, and silently
        //     leave KSP skipped — a false green: stale generated specs still compile and pass.
        //
        // So: declare the dependency on every `ksp<Target>Test` configuration, but as a PROVIDER that
        // only yields a coordinate for the configuration matching the final `kspHostTarget`. The
        // declaration happens at configuration time; the host decision is deferred to resolution.
        project.configurations.configureEach {
            val configurationName = name
            if (!configurationName.startsWith("ksp") || !configurationName.endsWith("Test")) return@configureEach
            project.dependencies.addProvider(
                configurationName,
                project.provider {
                    // An absent provider contributes no dependency, leaving non-host KSP
                    // configurations untouched.
                    if (configurationName == kspConfig()) {
                        "io.mcol.kotlin-behave:ksp:${extension.behaveVersion}"
                    } else {
                        null
                    }
                },
            )
        }

        project.tasks.withType(Test::class.java).configureEach { useJUnitPlatform() }
        project.configureTestRerunPolicy(extension)
        project.configureBehaveReports()

        // All source-set / task wiring is flag-dependent and MUST run after the consumer's `behave { }`
        // block. It can't be done in an eager `sourceSets.configureEach`, because the Kotlin
        // Multiplatform plugin realizes commonTest/<host>Test at ITS apply time — before the script
        // body runs `behave { }` — so an eager body would read `shareAcrossTargets` at its default and,
        // in non-sharing mode, wrongly add the generated dir to commonTest. afterEvaluate reads the
        // final flag values once.
        project.pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
            val kmp = project.extensions.getByType(KotlinMultiplatformExtension::class.java)
            project.afterEvaluate {
                val share = extension.shareAcrossTargets
                val host = extension.kspHostTarget
                val hostTestName = "${host}Test"
                val kspTaskName = "kspTestKotlin${host.replaceFirstChar { it.uppercase() }}"
                val generatedDir = project.layout.buildDirectory.dir("generated/ksp/$host/$hostTestName/kotlin")

                // When not sharing, features live on the host test source set unless the consumer set an
                // explicit dir; auto-default keeps the common case to a one-line `behave { }`. The
                // check is on whether the consumer ASSIGNED the property, not on its value — a module may
                // run non-sharing with features explicitly kept in `src/commonTest/resources`, which
                // a value comparison against the default would silently override.
                val featureDir = if (!share && !extension.isFeatureDirUserSet) {
                    "src/$hostTestName/resources"
                } else {
                    extension.featureDir
                }

                val ksp = project.extensions.getByType(KspExtension::class.java)
                ksp.arg("behave.projectDir", project.projectDir.absolutePath)
                ksp.arg("behave.featureDir", featureDir)

                // The processor reads .feature files straight from disk, so KSP — which only tracks
                // Kotlin sources for incrementality — would stay UP-TO-DATE when a .feature changes with
                // no Kotlin edit, leaving the generated *GherkinTest with stale embedded text. Declaring
                // the feature dir as an input re-runs generation whenever any .feature changes.
                val kspHostTask = project.tasks.named(kspTaskName)
                kspHostTask.configure {
                    inputs.dir(project.layout.projectDirectory.dir(featureDir))
                        .withPropertyName("behaveFeatureFiles")
                        .withPathSensitivity(PathSensitivity.RELATIVE)
                }

                // behave runtime + kotest engine + kotlin-test go on commonTest when sharing (so every
                // target compiles the generated spec) or the host test source set when not (host-only).
                val runtimeSourceSet = if (share) "commonTest" else hostTestName
                kmp.sourceSets.getByName(runtimeSourceSet).dependencies { addBehaveRuntime(extension, kotlinVersion) }
                // The JUnit-platform runner that actually executes the specs always runs on the host.
                kmp.sourceSets.getByName(hostTestName).dependencies {
                    implementation("io.kotest:kotest-runner-junit5:${extension.kotestVersion}")
                }
                if (extension.junitVintage == true) project.addJunitVintageEngine("${hostTestName}RuntimeOnly")

                if (share) {
                    // Share the host-generated *StepsSpec / *GherkinTest into commonTest so every target
                    // compiles it, and drop it from the host test source set's own srcDirs (it already
                    // inherits commonTest — avoids a duplicate class on the host target).
                    kmp.sourceSets.getByName("commonTest").kotlin.srcDir(generatedDir)
                    val genDirFile = generatedDir.get().asFile
                    val hostTest = kmp.sourceSets.getByName(hostTestName)
                    hostTest.kotlin.setSrcDirs(hostTest.kotlin.srcDirs.filter { it != genDirFile })

                    // KSP only runs on the host test compilation, but every target's test compile/link —
                    // including the host, whose implicit KSP dependency we broke by moving the generated
                    // dir out of its own srcDirs — consumes the generated sources via commonTest. So make
                    // every test compile/link/ksp task wait for the host KSP task (never itself).
                    project.tasks.matching {
                        it.name != kspTaskName &&
                            it.name.contains("Test") &&
                            (it.name.startsWith("compile") || it.name.startsWith("link") || it.name.startsWith("ksp"))
                    }.configureEach { dependsOn(kspHostTask) }
                }
                // When not sharing, the generated dir stays in the host test source set, so KSP's own
                // implicit compile→ksp dependency is intact — no extra wiring needed.
            }
        }
    }

    /** The behave runtime + kotest engine + kotlin-test, shared between the sharing / non-sharing modes. */
    private fun org.jetbrains.kotlin.gradle.plugin.KotlinDependencyHandler.addBehaveRuntime(
        extension: BehaveExtension,
        kotlinVersion: String,
    ) {
        // NOTE: this is the plain kotlin-test artifact, which carries the assertion functions but
        // NOT the `kotlin.test.Test` annotation — that `expect` annotation's actual lives in the
        // framework variant (kotlin-test-junit5). Kotlin picks that variant in its OWN afterEvaluate,
        // which runs before this plugin's, so a kotlin-test contributed from here can never be
        // rewritten (switching to `kotlin("test")` does not help — verified). Consumers whose test
        // source sets contain plain `kotlin.test.Test` unit tests alongside their behave specs must
        // therefore keep declaring kotlin-test themselves, in the `kotlin { }` DSL.
        implementation("org.jetbrains.kotlin:kotlin-test:$kotlinVersion")
        implementation("io.mcol.kotlin-behave:annotations:${extension.behaveVersion}")
        implementation("io.mcol.kotlin-behave:core:${extension.behaveVersion}")
        implementation("io.mcol.kotlin-behave:kotest:${extension.behaveVersion}")
        implementation("io.kotest:kotest-framework-engine:${extension.kotestVersion}")
    }
}
