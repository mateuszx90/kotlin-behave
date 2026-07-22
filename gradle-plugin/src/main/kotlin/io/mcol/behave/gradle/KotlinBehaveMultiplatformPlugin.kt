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
 *  - `useJUnitPlatform()` on the host `Test` task.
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
        }

        project.pluginManager.apply("com.google.devtools.ksp")
        // The kotest Gradle plugin wires the kotest engine into EVERY target's test task (js, wasmJs,
        // native, …), not just JVM/JUnit5 — this is what lets the generated FreeSpec run multiplatform.
        project.pluginManager.apply("io.kotest")

        val kotlinVersion = project.getKotlinPluginVersion()

        // Derived host-target names, read lazily so a consumer override of `kspHostTarget` still lands
        // on the right source sets / configurations (default target = "jvm").
        fun hostTestSourceSet() = "${extension.kspHostTarget}Test" // e.g. jvmTest / desktopTest
        fun kspConfig() = "ksp${extension.kspHostTarget.replaceFirstChar { it.uppercase() }}Test"
        fun generatedDir() = project.layout.buildDirectory
            .dir("generated/ksp/${extension.kspHostTarget}/${extension.kspHostTarget}Test/kotlin")

        project.pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
            val kmp = project.extensions.getByType(KotlinMultiplatformExtension::class.java)

            // commonTest: behave runtime + kotest engine + kotlin-test, so the generated spec
            // compiles for every target. Also share the host-generated *StepsSpec / *GherkinTest here
            // (added as a srcDir at configuration time so every target's compile picks it up).
            kmp.sourceSets.matching { it.name == "commonTest" }.configureEach {
                this.kotlin.srcDir(generatedDir())
                dependencies {
                    implementation("org.jetbrains.kotlin:kotlin-test:$kotlinVersion")
                    implementation("io.mcol.kotlin-behave:annotations:${extension.behaveVersion}")
                    implementation("io.mcol.kotlin-behave:core:${extension.behaveVersion}")
                    implementation("io.mcol.kotlin-behave:kotest:${extension.behaveVersion}")
                    implementation("io.kotest:kotest-framework-engine:${extension.kotestVersion}")
                }
            }
            // Host test source set: the JUnit-platform runner that actually executes the specs.
            kmp.sourceSets.matching { it.name == hostTestSourceSet() }.configureEach {
                dependencies {
                    implementation("io.kotest:kotest-runner-junit5:${extension.kotestVersion}")
                }
            }
        }

        // KSP processor on the host test compilation only; its output is shared into commonTest.
        // Added as the `ksp<Host>Test` configuration is realized (configuration time, NOT
        // afterEvaluate) — adding a processor after KSP has configured its task makes KSP see an
        // empty processor classpath and permanently skip generation.
        project.configurations.matching { it.name == kspConfig() }.configureEach {
            project.dependencies.add(name, "io.mcol.kotlin-behave:ksp:${extension.behaveVersion}")
        }

        project.tasks.withType(Test::class.java).configureEach { useJUnitPlatform() }

        // The rest needs the fully-evaluated source sets / tasks: KSP args, dropping the generated dir
        // from the host test source set, and the cross-target task dependency + feature-dir input.
        project.afterEvaluate {
            val kmp = project.extensions.getByType(KotlinMultiplatformExtension::class.java)
            val kspTaskName = "kspTestKotlin${extension.kspHostTarget.replaceFirstChar { it.uppercase() }}"
            val genDirFile = generatedDir().get().asFile

            val ksp = project.extensions.getByType(KspExtension::class.java)
            ksp.arg("behave.projectDir", project.projectDir.absolutePath)
            ksp.arg("behave.featureDir", extension.featureDir)

            // Drop the generated dir from the host test source set's own srcDirs (it already inherits
            // commonTest, where we added it — avoids a duplicate class on the host target).
            val hostTest = kmp.sourceSets.getByName(hostTestSourceSet())
            hostTest.kotlin.setSrcDirs(hostTest.kotlin.srcDirs.filter { it != genDirFile })

            // KSP only runs on the host test compilation, but every target's test compile/link —
            // including the host, whose implicit KSP dependency we broke by moving the generated dir
            // out of its own srcDirs — consumes the generated sources via commonTest. So make every
            // test compile/link/ksp task wait for the host KSP task (never itself).
            val kspHostTask = project.tasks.named(kspTaskName)
            // The processor reads .feature files straight from disk, so KSP — which only tracks Kotlin
            // sources for incrementality — would stay UP-TO-DATE when a .feature changes with no Kotlin
            // edit, leaving the generated *GherkinTest with stale embedded text. Declaring the feature
            // dir as an input re-runs generation whenever any .feature changes.
            kspHostTask.configure {
                inputs.dir(project.layout.projectDirectory.dir(extension.featureDir))
                    .withPropertyName("behaveFeatureFiles")
                    .withPathSensitivity(PathSensitivity.RELATIVE)
            }
            project.tasks.matching {
                it.name != kspTaskName &&
                    it.name.contains("Test") &&
                    (it.name.startsWith("compile") || it.name.startsWith("link") || it.name.startsWith("ksp"))
            }.configureEach { dependsOn(kspHostTask) }
        }
    }
}
