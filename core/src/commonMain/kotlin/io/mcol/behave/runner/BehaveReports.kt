package io.mcol.behave.runner

import io.mcol.behave.model.Feature
import io.mcol.behave.runner.CucumberJsonReport.FeatureRun

/**
 * Collects the outcome of every feature the process runs and writes the report files:
 *
 * | File            | Format                                    |
 * |-----------------|-------------------------------------------|
 * | `index.html`    | [HtmlReport] — open it in a browser       |
 * | `junit.xml`     | [JUnitXmlReport] — for CI dashboards      |
 * | `cucumber.json` | [CucumberJsonReport] — Cucumber ecosystem |
 *
 * The `:kotest` integration records each feature when its spec finishes and rewrites the files
 * right away, so the report is complete whenever the test JVM stops — no shutdown hook, no
 * project-level listener to register. The directory comes from the `behave.report.dir` system
 * property (the Gradle plugin sets it to `build/reports/behave/<testTaskName>`) and falls back
 * to [DEFAULT_DIRECTORY], resolved against the working directory.
 *
 * Writing is a no-op on platforms without file IO (JS); the collector still works there.
 */
object BehaveReports {
    const val REPORT_DIR_PROPERTY: String = "behave.report.dir"
    const val DEFAULT_DIRECTORY: String = "build/reports/behave"

    private val runs = LinkedHashMap<String, FeatureRun>()

    /** Records (or replaces) the outcome of the feature loaded from [path]. */
    fun record(path: String, feature: Feature, scenarios: List<ScenarioResult>) {
        runs[path] = FeatureRun(feature, RunResult(feature.name, scenarios), uri = path)
    }

    /** Everything recorded so far, in first-seen order. */
    fun recorded(): List<FeatureRun> = runs.values.toList()

    fun clear() {
        runs.clear()
    }

    /** The directory the reports go to: the `behave.report.dir` system property or [DEFAULT_DIRECTORY]. */
    fun directory(): String = getSystemProperty(REPORT_DIR_PROPERTY)?.takeIf { it.isNotBlank() } ?: DEFAULT_DIRECTORY

    /**
     * Writes `index.html`, `junit.xml` and `cucumber.json` for everything recorded so far into
     * [directory]. Returns the paths written — empty when the platform has no file IO.
     */
    fun write(directory: String = directory()): List<String> {
        val all = recorded()
        val files = mapOf(
            "index.html" to HtmlReport.render(all, generatedAt = currentTimestamp()),
            "junit.xml" to JUnitXmlReport.render(all.map { it.result }),
            "cucumber.json" to CucumberJsonReport.render(all),
        )
        return files.mapNotNull { (name, content) ->
            val path = "${directory.trimEnd('/')}/$name"
            if (writeTextFile(path, content)) path else null
        }
    }
}

/** Writes [content] to [path], creating parent directories. Returns `false` where file IO is unavailable. */
internal expect fun writeTextFile(path: String, content: String): Boolean

/** A human-readable "now" for the report footer, or `null` where no clock is available. */
internal expect fun currentTimestamp(): String?
