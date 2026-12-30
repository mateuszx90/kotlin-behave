package io.mcol.behave.gradle

import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

/**
 * The cached-vs-fresh choice for test runs.
 *
 * Consumers used to hardcode `outputs.upToDateWhen { false }` because a `.feature` edit left KSP
 * UP-TO-DATE and a stale generated spec still passed. That is fixed by the declared feature-dir KSP
 * input, so forcing re-runs is now a preference rather than a correctness fix — and it has to be
 * *selectable*, which is what these tests pin down. The second run in each case is the interesting
 * one: with caching honoured it must report UP-TO-DATE, and with a fresh run requested it must not.
 */
class TestRerunPolicyTest {
    private companion object {
        /** Version used for the stubbed behave artifacts — deliberately not a real one. */
        const val STUB_VERSION = "0.0.0-test"
    }

    private val projectDir = File("build/rerunPolicyTest").apply {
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
     * Empty stand-ins for the four `io.mcol.kotlin-behave` artifacts, in a file-backed Maven repo.
     *
     * The plugin declares them unconditionally, and they aren't on mavenCentral — without this the
     * consumer dies resolving `:kspTestKotlinProcessorClasspath` before any task runs. Nothing here
     * needs real content: this suite exercises the `Test` task's up-to-date behaviour, and an empty
     * processor jar just means KSP finds no providers and skips, which is fine. A plain release
     * version (not `-SNAPSHOT`) keeps the repo layout trivial.
     */
    private fun stubBehaveRepo(): File {
        val repo = File(projectDir, "stub-repo")
        listOf("annotations", "core", "kotest", "ksp").forEach { artifact ->
            val dir = File(repo, "io/mcol/kotlin-behave/$artifact/$STUB_VERSION").apply { mkdirs() }
            // A jar is just a zip; an empty one is two bytes of end-of-central-directory.
            java.util.zip.ZipOutputStream(File(dir, "$artifact-$STUB_VERSION.jar").outputStream()).close()
            File(dir, "$artifact-$STUB_VERSION.pom").writeText(
                """
                <project>
                  <modelVersion>4.0.0</modelVersion>
                  <groupId>io.mcol.kotlin-behave</groupId>
                  <artifactId>$artifact</artifactId>
                  <version>$STUB_VERSION</version>
                </project>
                """.trimIndent(),
            )
        }
        return repo
    }

    /** A JVM consumer with one trivial passing test, so the `test` task has something to run. */
    private fun consumer(behaveBlock: String = "") {
        val repo = stubBehaveRepo()
        write("settings.gradle.kts", """rootProject.name = "consumer"""")
        write(
            "build.gradle.kts",
            """
            plugins {
                id("io.mcol.kotlin-behave")
            }

            repositories {
                maven { url = uri("${repo.toURI()}") }
                mavenCentral()
            }

            behave {
                featureDir = "src/test/resources"
                behaveVersion = "$STUB_VERSION"
                $behaveBlock
            }

            // The stubbed processor jar is empty, and KSP's worker crashes rather than reporting
            // "no providers". Generation is covered by the other suites; this one only cares what
            // the `test` task does on a second invocation, so switch KSP off entirely.
            tasks.matching { it.name.startsWith("ksp") }.configureEach { enabled = false }
            """.trimIndent(),
        )
        write("src/test/resources/.gitkeep", "")
        // Uses only kotest, which the plugin wires from mavenCentral — the behave stubs stay unused.
        write(
            "src/test/kotlin/TrivialTest.kt",
            """
            import io.kotest.core.spec.style.FreeSpec

            class TrivialTest : FreeSpec({
                "it passes" { }
            })
            """.trimIndent(),
        )
    }

    private fun run(vararg args: String) = GradleRunner.create()
        .withProjectDir(projectDir)
        .withPluginClasspath()
        .withArguments(*args, "--stacktrace")
        .build()

    @Test
    fun `both entry points are registered under the behave group`() {
        consumer()
        val result = run("tasks", "--group", "behave")
        assertContains(result.output, BehaveTasks.CACHED)
        assertContains(result.output, BehaveTasks.FRESH)
    }

    @Test
    fun `by default an unchanged module is UP-TO-DATE on the second run`() {
        consumer()
        run("test")
        assertEquals(TaskOutcome.UP_TO_DATE, run("test").task(":test")?.outcome)
    }

    @Test
    fun `behaveTestFresh re-runs a test task that would otherwise be UP-TO-DATE`() {
        consumer()
        run(BehaveTasks.FRESH)
        // The whole point: same inputs, still executed.
        assertEquals(TaskOutcome.SUCCESS, run(BehaveTasks.FRESH).task(":test")?.outcome)
    }

    @Test
    fun `behaveTest honours caching on the second run`() {
        consumer()
        run(BehaveTasks.CACHED)
        assertEquals(TaskOutcome.UP_TO_DATE, run(BehaveTasks.CACHED).task(":test")?.outcome)
    }

    @Test
    fun `alwaysRerunTests in the build script opts a module in`() {
        consumer(behaveBlock = "alwaysRerunTests = true")
        run("test")
        assertEquals(TaskOutcome.SUCCESS, run("test").task(":test")?.outcome)
    }

    @Test
    fun `the gradle property overrides the build script in both directions`() {
        consumer(behaveBlock = "alwaysRerunTests = true")
        run("test")
        // -P wins over `alwaysRerunTests = true`, so caching comes back.
        assertEquals(
            TaskOutcome.UP_TO_DATE,
            run("test", "-P${BehaveExtension.RERUN_TESTS_PROPERTY}=false").task(":test")?.outcome,
        )
        // …and the same switch forces a re-run on a module that never opted in.
        consumer()
        run("test")
        assertEquals(
            TaskOutcome.SUCCESS,
            run("test", "-P${BehaveExtension.RERUN_TESTS_PROPERTY}=true").task(":test")?.outcome,
        )
    }
}
