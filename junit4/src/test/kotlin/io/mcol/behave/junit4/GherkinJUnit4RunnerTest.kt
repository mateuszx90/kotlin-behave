package io.mcol.behave.junit4

import io.mcol.behave.runner.BehaveReports
import io.mcol.behave.runner.loadFeature
import io.mcol.behave.steps.StepDefinitions
import io.mcol.behave.steps.steps
import org.junit.runner.JUnitCore
import org.junit.runner.RunWith
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

// ── Fixture: a feature with one scenario per outcome ────────────────────────

private const val FEATURE_PATH = "features/junit4_counter.feature"

private val featureText =
    """
    Feature: Counter

      Background:
        Given the counter is 0

      Scenario: increment once
        When I increment it
        Then the counter shows 1

      Scenario: wrong expectation
        When I increment it
        Then the counter shows 5

      Scenario: not implemented yet
        When I do something pending

      @wip
      Scenario: filtered out
        When I increment it
    """.trimIndent()

class CounterCtx {
    var count: Int = 0
}

private val hookLog = mutableListOf<String>()
private val wrapperLog = mutableListOf<String>()

private val counterSteps: StepDefinitions<CounterCtx> =
    steps(::CounterCtx) {
        BeforeAll { hookLog += "beforeAll" }
        AfterAll { hookLog += "afterAll" }
        Given("the counter is {int}") { params -> ctx.count = params[0] }
        When("I increment it") { ctx.count++ }
        When("I do something pending") { throw io.mcol.behave.steps.PendingException("later") }
        Then("the counter shows {int}") { params -> assertEquals<Int>(params[0], ctx.count) }
    }

@RunWith(GherkinJUnit4Runner::class)
class CounterGherkinTest :
    GherkinJUnit4Test<CounterCtx>(
        path = FEATURE_PATH,
        steps = counterSteps,
        tags = "not @wip",
        featureText = featureText,
        runScenario = { _, run ->
            wrapperLog += "open"
            run()
            wrapperLog += "close"
        },
    )

// ── Tests drive the runner through JUnitCore, exactly as a launcher would ────

class GherkinJUnit4RunnerTest {
    private val reportDir: File = Files.createTempDirectory("behave-junit4").toFile()

    @BeforeTest
    fun reset() {
        hookLog.clear()
        wrapperLog.clear()
        BehaveReports.clear()
        System.setProperty(BehaveReports.REPORT_DIR_PROPERTY, reportDir.path)
    }

    @AfterTest
    fun cleanup() {
        System.clearProperty(BehaveReports.REPORT_DIR_PROPERTY)
        reportDir.deleteRecursively()
    }

    @Test
    fun `every scenario is its own JUnit test with the matching outcome`() {
        val result = JUnitCore.runClasses(CounterGherkinTest::class.java)

        assertEquals(4, result.runCount, "one JUnit test per scenario")
        assertEquals(1, result.failureCount, "only the wrong expectation fails")
        assertEquals(2, result.assumptionFailureCount, "pending + tag-filtered are skipped")
        val failure = result.failures.single()
        assertContains(failure.description.methodName, "wrong expectation")
        assertContains(failure.message ?: "", "5")
    }

    @Test
    fun `BeforeAll and AfterAll run once around the feature`() {
        JUnitCore.runClasses(CounterGherkinTest::class.java)
        assertEquals(listOf("beforeAll", "afterAll"), hookLog)
    }

    @Test
    fun `the per-scenario wrapper wraps every executed scenario but not filtered ones`() {
        JUnitCore.runClasses(CounterGherkinTest::class.java)
        // 3 executed scenarios (the @wip one is filtered before the wrapper is entered).
        assertEquals(3, wrapperLog.count { it == "open" })
        assertEquals(3, wrapperLog.count { it == "close" })
    }

    @Test
    fun `the embedded feature text is registered and the report is written`() {
        JUnitCore.runClasses(CounterGherkinTest::class.java)

        assertEquals("Counter", loadFeature(FEATURE_PATH).name, "feature resolved from the embedded text")
        val html = reportDir.resolve("index.html").readText()
        assertContains(html, "Feature:</span> Counter")
        assertContains(html, """<details class="scenario failed" open>""")
        assertContains(reportDir.resolve("junit.xml").readText(), """tests="4" failures="1" skipped="2"""")
    }

    @Test
    fun `off Android there is no additional test output directory`() {
        assertEquals(null, androidAdditionalTestOutputDir())
    }
}
