package io.mcol.behave.runner

import io.mcol.behave.steps.PendingException
import io.mcol.behave.steps.StepDefinitions
import io.mcol.behave.steps.steps
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** [GherkinScenarioTests] drives one scenario at a time, the way a generated `@Test` does. */
class GherkinScenarioTestsTest {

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
            Given("the counter is {int}") { params -> ctx.count = params[0] as Int }
            When("I increment it") { ctx.count++ }
            When("I do something pending") { throw PendingException("later") }
            Then("the counter shows {int}") { params -> assertEquals(params[0] as Int, ctx.count) }
        }

    private var instances = 0

    private fun tests(tags: String? = "not @wip") = GherkinScenarioTests(
        // A fresh path per instance: the feature cache and the registry are keyed by path.
        path = "scenario_tests/counter_${instances++}.feature",
        steps = counterSteps,
        tags = tags,
        featureText = featureText,
        runScenario = { _, run ->
            wrapperLog += "open"
            run()
            wrapperLog += "close"
        },
    )

    @Test
    fun `a passing scenario completes normally`() = runTest {
        tests().runScenario(0, "increment once")
    }

    @Test
    fun `a failing scenario throws the step's error`() = runTest {
        val error = assertFailsWith<AssertionError> { tests().runScenario(1, "wrong expectation") }
        assertContains(error.message ?: "", "5")
    }

    @Test
    fun `pending and tag-filtered scenarios do not fail`() = runTest {
        val t = tests()
        t.runScenario(2, "not implemented yet")
        t.runScenario(3, "filtered out")
    }

    @Test
    fun `a feature that drifted from the generated class fails loudly`() = runTest {
        assertFailsWith<IllegalStateException> { tests().runScenario(0, "increment twice") }
        assertFailsWith<IllegalStateException> { tests().runScenario(9, "increment once") }
    }

    @Test
    fun `BeforeAll runs once before the first scenario and AfterAll after the last one`() = runTest {
        val t = tests()
        runCatching { t.runScenario(1, "wrong expectation") }
        runCatching { t.runScenario(1, "wrong expectation") }
        assertEquals(listOf("beforeAll"), hookLog)
        t.runScenario(0, "increment once")
        t.runScenario(2, "not implemented yet")
        assertEquals(listOf("beforeAll"), hookLog, "AfterAll waits for every scenario of the feature")
        t.runScenario(3, "filtered out")
        assertEquals(listOf("beforeAll", "afterAll"), hookLog)
    }

    @Test
    fun `the per-scenario wrapper wraps executed scenarios but not filtered ones`() = runTest {
        val t = tests()
        t.runScenario(0, "increment once")
        t.runScenario(3, "filtered out")
        assertEquals(listOf("open", "close"), wrapperLog)
    }

    @Test
    fun `the embedded feature text is registered and every run is recorded for the report`() = runTest {
        val t = tests()
        t.runScenario(0, "increment once")
        assertEquals("Counter", t.feature.name)
        val run = BehaveReports.recorded().single { it.uri == t.path }
        assertTrue(run.result.scenarios.single().passed)
    }
}
