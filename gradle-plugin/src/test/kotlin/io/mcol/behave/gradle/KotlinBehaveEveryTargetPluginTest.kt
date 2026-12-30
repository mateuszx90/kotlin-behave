package io.mcol.behave.gradle

import org.gradle.testkit.runner.GradleRunner
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertTrue

/**
 * Functional test for the Kotlin Multiplatform path: `plugins { kotlin("multiplatform");
 * id("io.mcol.kotlin-behave") }` must wire `commonTest`, the per-target KSP configurations and
 * the JUnit Platform runner — without the plugin trying to add Kotlin/JVM on top of KMP.
 */
class KotlinBehaveEveryTargetPluginTest {
    private val projectDir = File("build/functionalTestKmp").apply {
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

    private fun wiringReportBuildScript(behaveBlock: String = "", compose: Boolean = false) =
        """
        plugins {
            kotlin("multiplatform")
            ${if (compose) {
            """kotlin("plugin.compose")
            id("org.jetbrains.compose")"""
        } else {
            ""
        }}
            id("io.mcol.kotlin-behave")
        }

        repositories {
            mavenCentral()
        }

        kotlin {
            jvm()
            linuxX64()
        }

        $behaveBlock

        tasks.register("wiringReport") {
            val report = configurations.names.sorted().filter { it.startsWith("ksp") || it.endsWith("Implementation") || it.endsWith("RuntimeOnly") }
                .associateWith { name ->
                    configurations.getByName(name).dependencies.map { "${'$'}{it.group}:${'$'}{it.name}" }
                }
            doLast {
                report.forEach { (configuration, dependencies) ->
                    dependencies.forEach { println("WIRING ${'$'}configuration -> ${'$'}it") }
                }
            }
        }
        """.trimIndent()

    private fun runner(vararg arguments: String) = GradleRunner.create()
        .withProjectDir(projectDir)
        .withPluginClasspath()
        .withArguments(*arguments, "--stacktrace")

    @Test
    fun `a multiplatform module wires commonTest, every target's KSP configuration and the JUnit platform runner`() {
        write("settings.gradle.kts", """rootProject.name = "kmp-consumer"""")
        write("build.gradle.kts", wiringReportBuildScript())

        val result = runner("wiringReport").build()
        val wiring = result.output.lines().filter { it.startsWith("WIRING ") }

        // commonTest holds the runtime + the annotations, so one step class serves every target.
        assertContains(wiring, "WIRING commonTestImplementation -> io.mcol.kotlin-behave:core")
        assertContains(wiring, "WIRING commonTestImplementation -> io.mcol.kotlin-behave:kotest")
        assertContains(wiring, "WIRING commonTestImplementation -> io.mcol.kotlin-behave:annotations")
        assertContains(wiring, "WIRING commonTestImplementation -> io.kotest:kotest-framework-engine")

        // The processor runs per target test compilation — JVM and native alike.
        assertContains(wiring, "WIRING kspJvmTest -> io.mcol.kotlin-behave:ksp")
        assertContains(wiring, "WIRING kspLinuxX64Test -> io.mcol.kotlin-behave:ksp")

        // The generated kotlin.test class on the native target needs the @Test annotation.
        assertContains(wiring, "WIRING linuxX64TestImplementation -> org.jetbrains.kotlin:kotlin-test")

        // Only the JVM-backed target gets the JUnit Platform launcher and the vintage engine.
        assertContains(wiring, "WIRING jvmTestImplementation -> io.kotest:kotest-runner-junit5")
        assertContains(wiring, "WIRING jvmTestRuntimeOnly -> org.junit.vintage:junit-vintage-engine")
        assertTrue(
            wiring.none { it.startsWith("WIRING linuxX64Test") && it.contains("kotest-runner-junit5") },
            "kotest-runner-junit5 is JVM-only and must not leak into a native source set:\n$wiring",
        )
    }

    @Test
    fun `native test compilations get the kotlin-test flavour, JVM ones the Kotest one`() {
        write("settings.gradle.kts", """rootProject.name = "kmp-consumer"""")
        write(
            "build.gradle.kts",
            wiringReportBuildScript(
                """
                tasks.register("behaveKspOptionsReport") {
                    val options = tasks.withType<com.google.devtools.ksp.gradle.KspAATask>()
                        .associate { it.name to it.kspConfig.processorOptions }
                    doLast {
                        options.forEach { (task, opts) ->
                            println("KSPOPT ${'$'}task -> " + opts.get().entries.joinToString(",") { "${'$'}{it.key}=${'$'}{it.value}" })
                        }
                    }
                }
                """.trimIndent(),
            ),
        )

        val result = runner("behaveKspOptionsReport").build()
        val options = result.output.lines().filter { it.startsWith("KSPOPT ") }

        // kotlin.test's runner is the only one on Kotlin/Native: one @Test per scenario, feature embedded.
        assertTrue(
            options.any { it.startsWith("KSPOPT kspTestKotlinLinuxX64 -> ") && it.contains("behave.runner=kotlin-test") },
            "expected behave.runner=kotlin-test on the native test KSP task:\n$options",
        )
        // The JVM test stays a Kotest spec reading the feature from the classpath.
        assertTrue(
            options.none { it.startsWith("KSPOPT kspTestKotlinJvm") && (it.contains("behave.runner") || it.contains("embedFeatures")) },
            "the JVM test compilation keeps the default Kotest flavour:\n$options",
        )
    }

    @Test
    fun `the JVM test KSP task writes the shared specs and every other test KSP task runs after it`() {
        write("settings.gradle.kts", """rootProject.name = "kmp-consumer"""")
        write(
            "build.gradle.kts",
            wiringReportBuildScript(
                """
                tasks.register("behaveSharedSpecReport") {
                    // Snapshot first: resolving a task's dependencies may realise further tasks,
                    // and iterating the live collection meanwhile throws ConcurrentModificationException.
                    val kspTasks = tasks.withType<com.google.devtools.ksp.gradle.KspAATask>().toList()
                    doLast {
                        kspTasks.forEach { t ->
                            println("KSPOPT ${'$'}{t.name} -> " + t.kspConfig.processorOptions.get().entries.joinToString(",") { "${'$'}{it.key}=${'$'}{it.value}" })
                            println("KSPDEP ${'$'}{t.name} -> " + t.taskDependencies.getDependencies(t).map { it.name }.sorted().joinToString(","))
                        }
                        println("SRCDIR commonTest -> " + kotlin.sourceSets.getByName("commonTest").kotlin.srcDirs.joinToString(",") { it.path })
                    }
                }
                """.trimIndent(),
            ),
        )

        val result = runner("behaveSharedSpecReport").build()
        val lines = result.output.lines()
        val sharedDir = File(projectDir, "build/generated/behave/commonTest/kotlin").absolutePath

        val jvm = lines.first { it.startsWith("KSPOPT kspTestKotlinJvm -> ") }
        assertTrue(jvm.contains("behave.sharedSpecWriter=true"), "the JVM test compilation writes the shared specs:\n$jvm")
        assertTrue(jvm.contains("behave.sharedSpecDir=$sharedDir"), jvm)
        // Windows writes the directory with backslashes.
        assertTrue(jvm.contains("behave.sharedSourceDirs=") && jvm.replace('\\', '/').contains("src/commonTest/kotlin"), jvm)

        val native = lines.first { it.startsWith("KSPOPT kspTestKotlinLinuxX64 -> ") }
        assertTrue(native.contains("behave.sharedSpecDir=$sharedDir"), native)
        assertTrue(!native.contains("sharedSpecWriter"), "only one compilation writes:\n$native")

        val nativeDeps = lines.first { it.startsWith("KSPDEP kspTestKotlinLinuxX64 -> ") }
        assertTrue(nativeDeps.contains("kspTestKotlinJvm"), "the native test KSP task waits for the writer:\n$nativeDeps")

        val srcDirs = lines.first { it.startsWith("SRCDIR commonTest -> ") }
        assertTrue(srcDirs.contains(sharedDir), "the shared directory is a commonTest source directory:\n$srcDirs")
    }

    @Test
    fun `xcTestSwiftDir puts the XCTest options on the native test KSP task only`() {
        write("settings.gradle.kts", """rootProject.name = "kmp-consumer"""")
        write(
            "build.gradle.kts",
            wiringReportBuildScript(
                """
                behave {
                    xcTestSwiftDir = "ios/UITests/Generated"
                    xcTestModule = "SharedTests"
                }
                tasks.register("behaveKspOptionsReport") {
                    val options = tasks.withType<com.google.devtools.ksp.gradle.KspAATask>()
                        .associate { it.name to it.kspConfig.processorOptions }
                    doLast {
                        options.forEach { (task, opts) ->
                            println("KSPOPT ${'$'}task -> " + opts.get().entries.joinToString(",") { "${'$'}{it.key}=${'$'}{it.value}" })
                        }
                    }
                }
                """.trimIndent(),
            ),
        )

        val result = runner("behaveKspOptionsReport").build()
        val options = result.output.lines().filter { it.startsWith("KSPOPT ") }
        val native = options.single { it.startsWith("KSPOPT kspTestKotlinLinuxX64 -> ") }
        assertTrue(native.contains("behave.xctest.swiftDir=${File(projectDir, "ios/UITests/Generated").absolutePath}"), native)
        assertTrue(native.contains("behave.xctest.module=SharedTests"), native)
        assertTrue(native.contains("behave.xctest.tag=@e2e"), native)
        assertTrue(options.none { it.startsWith("KSPOPT kspTestKotlinJvm") && it.contains("xctest") }, "JVM stays untouched:\n$options")
    }

    @Test
    fun `junitVintage can be switched off`() {
        write("settings.gradle.kts", """rootProject.name = "kmp-consumer"""")
        write("build.gradle.kts", wiringReportBuildScript("behave { junitVintage = false }"))

        val result = runner("wiringReport").build()
        val wiring = result.output.lines().filter { it.startsWith("WIRING ") }

        assertContains(wiring, "WIRING jvmTestImplementation -> io.kotest:kotest-runner-junit5")
        assertTrue(
            wiring.none { it.contains("junit-vintage-engine") },
            "Expected no vintage engine when junitVintage = false:\n$wiring",
        )
    }

    @Test
    fun `a Compose module gets the Compose UI test stack on commonTest and every JVM target`() {
        write("settings.gradle.kts", """rootProject.name = "kmp-consumer"""")
        write("build.gradle.kts", wiringReportBuildScript(compose = true))

        val result = runner("wiringReport").build()
        val wiring = result.output.lines().filter { it.startsWith("WIRING ") }

        assertContains(wiring, "WIRING commonTestImplementation -> org.jetbrains.compose.ui:ui-test")
        assertTrue(
            wiring.any { it.startsWith("WIRING jvmTestImplementation -> org.jetbrains.compose.desktop:desktop-jvm-") },
            "the JVM target's tests need the Skiko runtime for the current OS:\n$wiring",
        )
        assertTrue(
            wiring.none { it.startsWith("WIRING linuxX64Test") && it.contains("compose.desktop") },
            "the desktop runtime is JVM-only:\n$wiring",
        )
    }

    @Test
    fun `composeUiTests can be switched off`() {
        write("settings.gradle.kts", """rootProject.name = "kmp-consumer"""")
        write("build.gradle.kts", wiringReportBuildScript("behave { composeUiTests = false }", compose = true))

        val result = runner("wiringReport").build()
        val wiring = result.output.lines().filter { it.startsWith("WIRING ") }

        // The Compose plugin's own `jvmDev` (hot reload) wiring is not ours; only test configurations count.
        val testWiring = wiring.filter { it.substringBefore(" -> ").endsWith("TestImplementation") }
        assertTrue(testWiring.none { it.contains("org.jetbrains.compose") }, "Expected no Compose test wiring:\n$wiring")
    }

    @Test
    fun `a module without the Compose plugin gets no Compose wiring`() {
        write("settings.gradle.kts", """rootProject.name = "kmp-consumer"""")
        write("build.gradle.kts", wiringReportBuildScript())

        val result = runner("wiringReport").build()
        val wiring = result.output.lines().filter { it.startsWith("WIRING ") }

        // The Compose plugin's own `jvmDev` (hot reload) wiring is not ours; only test configurations count.
        val testWiring = wiring.filter { it.substringBefore(" -> ").endsWith("TestImplementation") }
        assertTrue(testWiring.none { it.contains("org.jetbrains.compose") }, "Expected no Compose test wiring:\n$wiring")
    }

    /**
     * Documents the ordering constraint: above the multiplatform plugin, this plugin cannot see
     * it and applies Kotlin/JVM instead, so the Kotlin plugin's own extension clashes. Nothing
     * the plugin can do about the wording — the Kotlin plugin throws before any of our hooks run.
     */
    @Test
    fun `applying the plugin above the multiplatform plugin fails the build`() {
        write("settings.gradle.kts", """rootProject.name = "kmp-consumer"""")
        write(
            "build.gradle.kts",
            """
            plugins {
                id("io.mcol.kotlin-behave")
                kotlin("multiplatform")
            }

            repositories {
                mavenCentral()
            }
            """.trimIndent(),
        )

        val result = runner("tasks").buildAndFail()

        assertContains(result.output, "Cannot add extension with name 'kotlin'")
    }
}
