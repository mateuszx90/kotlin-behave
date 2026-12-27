package io.mcol.behave.runner

import io.mcol.behave.model.Feature
import io.mcol.behave.model.Keyword
import io.mcol.behave.model.Scenario
import io.mcol.behave.model.Step
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BehaveReportsTest {
    private val dir: File = Files.createTempDirectory("behave-report").toFile()
    private val feature = Feature("Counter", scenarios = listOf(Scenario("adds", listOf(Step(Keyword.WHEN, "I add")))))

    @BeforeTest
    fun reset() {
        BehaveReports.clear()
        System.clearProperty(BehaveReports.REPORT_DIR_PROPERTY)
    }

    @AfterTest
    fun cleanup() {
        BehaveReports.clear()
        System.clearProperty(BehaveReports.REPORT_DIR_PROPERTY)
        dir.deleteRecursively()
    }

    @Test
    fun `writes html, junit xml and cucumber json into the directory`() {
        BehaveReports.record("features/counter.feature", feature, listOf(ScenarioResult("adds", passed = true)))

        val written = BehaveReports.write(dir.resolve("nested/out").path)

        assertEquals(3, written.size)
        val html = dir.resolve("nested/out/index.html").readText()
        assertContains(html, "Feature:</span> Counter")
        assertContains(dir.resolve("nested/out/junit.xml").readText(), """<testsuite name="Counter"""")
        assertContains(dir.resolve("nested/out/cucumber.json").readText(), "\"name\":\"Counter\"")
    }

    @Test
    fun `the report directory comes from the system property and falls back to the default`() {
        assertEquals(BehaveReports.DEFAULT_DIRECTORY, BehaveReports.directory())
        System.setProperty(BehaveReports.REPORT_DIR_PROPERTY, dir.path)
        assertEquals(dir.path, BehaveReports.directory())
    }

    @Test
    fun `recording the same feature twice replaces its run`() {
        BehaveReports.record("features/counter.feature", feature, listOf(ScenarioResult("adds", passed = false)))
        BehaveReports.record("features/counter.feature", feature, listOf(ScenarioResult("adds", passed = true)))

        val runs = BehaveReports.recorded()
        assertEquals(1, runs.size)
        assertTrue(runs.single().result.scenarios.single().passed)
    }
}
