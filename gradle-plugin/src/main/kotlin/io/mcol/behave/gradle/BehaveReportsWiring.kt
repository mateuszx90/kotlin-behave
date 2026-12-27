package io.mcol.behave.gradle

import org.gradle.api.Project
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.testing.Test
import org.gradle.process.CommandLineArgumentProvider
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeTest

/** System property the runtime reads for the report directory (`BehaveReports.REPORT_DIR_PROPERTY`). */
private const val REPORT_DIR_PROPERTY: String = "behave.report.dir"

/** The same setting for Kotlin/Native test binaries, which read the environment instead. */
private const val REPORT_DIR_ENVIRONMENT: String = "BEHAVE_REPORT_DIR"

/** Report directories live under `build/<REPORT_ROOT>/<testTaskName>`. */
private const val REPORT_ROOT: String = "reports/behave"

/** Task printing the report links; every test task (JVM and connected) is finalized by it. */
internal const val REPORT_TASK: String = "behaveReport"

/** Where AGP copies an instrumented run's `additionalTestOutputDir` files to. */
private const val CONNECTED_OUTPUT_ROOT: String = "outputs/connected_android_test_additional_output"

/**
 * Hands the test JVM its report directory without making the absolute path a task input: it says
 * where output goes, not what the tests do, and tracking it would make a build-cache entry of one
 * checkout useless in every other (git worktrees above all).
 */
internal class ReportDirectoryArgument(@get:Internal val directory: String) : CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> = listOf("-D$REPORT_DIR_PROPERTY=$directory")
}

/**
 * Every test task gets its own report directory — `build/reports/behave/<taskName>` — through
 * the `behave.report.dir` system property the runtime reads, declared as a task output so it
 * survives up-to-date checks and the build cache. The `behaveReport` task finalizes each test
 * task and prints the `index.html` links, so the report is announced even when tests fail (a
 * `doLast` on the test task itself would be skipped on failure). Configuration-cache safe: the
 * closures capture providers and files, never the project.
 */
internal fun Project.configureBehaveReports() {
    val reportRoot = layout.buildDirectory.dir(REPORT_ROOT)
    val connectedRoot = layout.buildDirectory.dir(CONNECTED_OUTPUT_ROOT)
    val reportTask = tasks.register(REPORT_TASK) {
        group = "verification"
        description = "Prints the location of every kotlin-behave HTML report written by the test tasks."
        val root = reportRoot.get().asFile
        val connected = connectedRoot.get().asFile
        outputs.upToDateWhen { false }
        doLast {
            root.listFiles()
                ?.filter { it.isDirectory }
                ?.sortedBy { it.name }
                ?.mapNotNull { dir -> dir.resolve("index.html").takeIf { it.isFile } }
                ?.forEach { logger.lifecycle("kotlin-behave report (${it.parentFile.name}): ${it.toURI()}") }
            // Instrumented runs: AGP pulls `<additionalTestOutputDir>/behave/` per device.
            connected.takeIf { it.isDirectory }
                ?.walkTopDown()
                ?.filter { it.isFile && it.name == "index.html" && it.parentFile.name == "behave" }
                ?.sortedBy { it.path }
                ?.forEach {
                    val label = it.parentFile.parentFile.relativeTo(connected).path
                    logger.lifecycle("kotlin-behave report ($label): ${it.toURI()}")
                }
        }
    }
    tasks.withType(Test::class.java).configureEach {
        val reportDir = reportRoot.map { it.dir(name) }
        jvmArgumentProviders.add(ReportDirectoryArgument(reportDir.get().asFile.absolutePath))
        outputs.dir(reportDir)
        finalizedBy(reportTask)
    }
    // Kotlin/Native test binaries (iOS simulator, macOS, Linux hosts) have no system
    // properties; the runtime reads the same setting from the environment instead. The
    // absolute path is not tracked as an input — it is an output location, not a behaviour.
    tasks.withType(KotlinNativeTest::class.java).configureEach {
        val reportDir = reportRoot.map { it.dir(name) }
        val path = reportDir.get().asFile.absolutePath
        environment(REPORT_DIR_ENVIRONMENT, path, false)
        // An iOS simulator test is spawned through `xcrun simctl spawn`, which hands the child
        // only the variables prefixed `SIMCTL_CHILD_` (prefix stripped). Harmless elsewhere.
        environment("SIMCTL_CHILD_$REPORT_DIR_ENVIRONMENT", path, false)
        outputs.dir(reportDir)
        finalizedBy(reportTask)
    }
}
