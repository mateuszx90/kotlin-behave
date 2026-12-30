package io.mcol.behave.gradle

import org.gradle.testkit.runner.GradleRunner
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertTrue

/**
 * Functional test for the Android target of a multiplatform module: the plugin wires the
 * instrumented test source set fully — runtime, `:junit4`, `androidx.test:runner`, the KSP
 * processor — moves that source set to the `test` tree so it sees `commonTest`, and defaults
 * `testInstrumentationRunner` to `AndroidJUnitRunner` without overriding a build script's choice.
 *
 * The Android Gradle Plugin comes from the plugin-under-test classpath (see
 * `functionalTestPlugins` in the build script). Needs an Android SDK; skipped when none is found
 * (CI without one), and printed as such.
 */
class KotlinBehaveAndroidPluginTest {
    private val projectDir = File("build/functionalTestAndroid").apply {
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

    /** `ANDROID_HOME`, `ANDROID_SDK_ROOT`, the checkout's `local.properties`, or the default macOS path. */
    private fun sdkDir(): File? = listOfNotNull(
        System.getenv("ANDROID_HOME"),
        System.getenv("ANDROID_SDK_ROOT"),
        generateSequence(File("").absoluteFile) { it.parentFile }
            .map { it.resolve("local.properties") }
            .firstOrNull { it.isFile }
            ?.readLines()
            ?.firstOrNull { it.startsWith("sdk.dir=") }
            ?.removePrefix("sdk.dir="),
        System.getProperty("user.home")?.let { "$it/Library/Android/sdk" },
    ).map(::File).firstOrNull { it.isDirectory }

    private fun buildScript(androidBlock: String) =
        """
        plugins {
            kotlin("multiplatform")
            id("com.android.library")
            id("io.mcol.kotlin-behave")
        }

        repositories {
            google()
            mavenCentral()
        }

        kotlin {
            androidTarget()
            jvm()
        }

        android {
            namespace = "io.mcol.behave.consumer"
            compileSdk = 36
            $androidBlock
        }

        tasks.register("wiringReport") {
            val report = configurations.names.sorted().filter { it.startsWith("ksp") || it.endsWith("Implementation") }
                .associateWith { name ->
                    configurations.getByName(name).dependencies.map { "${'$'}{it.group}:${'$'}{it.name}" }
                }
            val runner = android.defaultConfig.testInstrumentationRunner
            val instrumentedDependsOn = kotlin.sourceSets.getByName("androidInstrumentedTest").dependsOn.map { it.name }
            doLast {
                report.forEach { (configuration, dependencies) ->
                    dependencies.forEach { println("WIRING ${'$'}configuration -> ${'$'}it") }
                }
                println("RUNNER ${'$'}runner")
            println("TEST_DEPENDS_ON ${'$'}{tasks.named("test").get().dependsOn.map { it.toString() }.sorted()}")
                println("INSTRUMENTED_DEPENDS_ON ${'$'}{instrumentedDependsOn.sorted()}")
            }
        }
        """.trimIndent()

    private fun runWiringReport(androidBlock: String = ""): List<String>? {
        val sdk = sdkDir()
        if (sdk == null) {
            println("SKIPPED ${this::class.simpleName}: no Android SDK found")
            return null
        }
        write(
            "settings.gradle.kts",
            """
            pluginManagement {
                repositories {
                    google()
                    mavenCentral()
                    gradlePluginPortal()
                }
            }
            rootProject.name = "android-consumer"
            """.trimIndent(),
        )
        write("local.properties", "sdk.dir=${sdk.path}")
        // AGP 9 pairs `com.android.library` with KMP only on its classic DSL, which is what the
        // plugin's reflection targets (`android.defaultConfig`); the new-DSL KMP library plugin
        // has no `defaultConfig` and the plugin leaves it alone.
        write("gradle.properties", "android.builtInKotlin=false\nandroid.newDsl=false\n")
        write("build.gradle.kts", buildScript(androidBlock))
        val result = GradleRunner.create()
            .withProjectDir(projectDir)
            .withPluginClasspath()
            .withArguments("wiringReport", "--stacktrace")
            .build()
        return result.output.lines()
    }

    @Test
    fun `the instrumented source set gets the JUnit 4 stack, sees commonTest and defaults the runner`() {
        val output = runWiringReport() ?: return
        val wiring = output.filter { it.startsWith("WIRING ") }

        assertContains(wiring, "WIRING androidInstrumentedTestImplementation -> io.mcol.kotlin-behave:core")
        assertContains(wiring, "WIRING androidInstrumentedTestImplementation -> io.mcol.kotlin-behave:annotations")
        assertContains(wiring, "WIRING androidInstrumentedTestImplementation -> io.mcol.kotlin-behave:junit4")
        assertContains(wiring, "WIRING androidInstrumentedTestImplementation -> androidx.test:runner")
        assertTrue(
            wiring.none { it.startsWith("WIRING androidInstrumentedTest") && it.contains("kotest") },
            "Kotest cannot run on a device and must stay out of the instrumented source set:\n$wiring",
        )
        assertContains(wiring, "WIRING kspAndroidAndroidTest -> io.mcol.kotlin-behave:ksp")
        assertContains(wiring, "WIRING kspAndroidTest -> io.mcol.kotlin-behave:ksp")

        assertContains(output, "RUNNER androidx.test.runner.AndroidJUnitRunner")
        val dependsOn = output.first { it.startsWith("INSTRUMENTED_DEPENDS_ON ") }
        assertTrue("commonTest" in dependsOn, "androidInstrumentedTest must depend on commonTest: $dependsOn")
        // AGP's `test` only runs the Android unit tests on its own; the JVM target's scenarios join it.
        val testDependsOn = output.first { it.startsWith("TEST_DEPENDS_ON ") }
        assertTrue("jvmTest" in testDependsOn, "`test` must run the JVM target's tests too: $testDependsOn")
    }

    @Test
    fun `a runner chosen in the build script is left alone`() {
        val output = runWiringReport(
            """defaultConfig { testInstrumentationRunner = "io.mcol.behave.consumer.CustomRunner" }""",
        ) ?: return
        assertContains(output, "RUNNER io.mcol.behave.consumer.CustomRunner")
    }
}
