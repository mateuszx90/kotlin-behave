package io.mcol.behave.gradle

import org.gradle.testkit.runner.GradleRunner
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse

/**
 * Functional tests for `io.mcol.kotlin-behave.multiplatform`, focused on the host-target wiring.
 */
class KotlinBehaveMultiplatformPluginTest {
    private val projectDir = File("build/functionalTestMultiplatform").apply {
        deleteRecursively()
        mkdirs()
    }

    @AfterTest
    fun cleanup() {
        projectDir.deleteRecursively()
    }

    private fun write(path: String, text: String) {
        File(projectDir, path).apply { parentFile.mkdirs() }.writeText(text)
    }

    /**
     * Regression test. `kspHostTarget` used to be read through a `configurations.matching { }`
     * predicate, which Gradle evaluates as each configuration is realized. A consumer whose KMP
     * targets come from convention plugins applied BEFORE this one already has `kspDesktopTest`
     * realized by then, so the predicate ran against the DEFAULT host ("jvm"), never matched, and
     * the processor was never added — leaving `kspTestKotlinDesktop` permanently SKIPPED. That
     * failure is silent and produces a FALSE GREEN: previously-generated `*StepsSpec` files still
     * compile and their tests still pass, so only a clean build reveals the missing generation.
     */
    @Test
    fun `the KSP processor lands on the host target's configuration when kspHostTarget is overridden`() {
        write("settings.gradle.kts", """rootProject.name = "consumer"""")
        write(
            "build.gradle.kts",
            """
            plugins {
                id("org.jetbrains.kotlin.multiplatform")
                id("io.mcol.kotlin-behave.multiplatform")
            }

            repositories {
                mavenCentral()
            }

            // Declared BEFORE `behave { }` on purpose: this mirrors the real consumer shape where the
            // KMP targets (and therefore the ksp<Target>Test configurations) already exist by the time
            // the host target is chosen.
            kotlin {
                jvm()
                jvm("desktop")
            }

            behave {
                kspHostTarget = "desktop"
                shareAcrossTargets = false
            }

            tasks.register("printKspProcessors") {
                val desktop = configurations.getByName("kspDesktopTest").dependencies.map { it.name }
                val jvm = configurations.getByName("kspJvmTest").dependencies.map { it.name }
                doLast {
                    println("DESKTOP_PROCESSORS=" + desktop)
                    println("JVM_PROCESSORS=" + jvm)
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withPluginClasspath()
            .withArguments("printKspProcessors", "--stacktrace")
            .build()

        // The chosen host target gets the processor...
        assertContains(result.output, "DESKTOP_PROCESSORS=[ksp]")
        // ...and the other targets stay untouched, so KSP runs exactly once.
        assertFalse(
            result.output.contains("JVM_PROCESSORS=[ksp]"),
            "The processor must only be added to the host target's KSP configuration:\n${result.output}",
        )
    }

    /**
     * Regression test. Non-sharing mode re-defaults the feature dir to the host test source set, but
     * used to detect "consumer didn't choose one" by comparing [BehaveExtension.featureDir] against
     * the default value. A consumer that explicitly keeps its features in `src/commonTest/resources`
     * — the mobile shape: features in commonTest, steps and generated specs on the desktop host —
     * assigns exactly that default value, so its choice was silently overridden and KSP then failed
     * on a `src/desktopTest/resources` input directory that does not exist.
     */
    @Test
    fun `an explicit featureDir survives non-sharing mode even when it equals the default`() {
        write("settings.gradle.kts", """rootProject.name = "consumer"""")
        write("src/commonTest/resources/features/.gitkeep", "")
        write(
            "build.gradle.kts",
            """
            plugins {
                id("org.jetbrains.kotlin.multiplatform")
                id("io.mcol.kotlin-behave.multiplatform")
            }

            repositories {
                mavenCentral()
            }

            kotlin {
                jvm("desktop")
            }

            behave {
                kspHostTarget = "desktop"
                shareAcrossTargets = false
                featureDir = "src/commonTest/resources"
            }

            // The KSP args are set in the plugin's afterEvaluate, so read them in doLast; the
            // extension itself is looked up on the PROJECT (inside a task block `the<T>()` would
            // resolve against the task's own extension container).
            val kspExtension = project.extensions.getByType(com.google.devtools.ksp.gradle.KspExtension::class.java)
            tasks.register("printFeatureDir") {
                doLast {
                    println("FEATURE_DIR=" + kspExtension.arguments["behave.featureDir"])
                }
            }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withPluginClasspath()
            .withArguments("printFeatureDir", "--stacktrace")
            .build()

        assertContains(result.output, "FEATURE_DIR=src/commonTest/resources")
    }
}
