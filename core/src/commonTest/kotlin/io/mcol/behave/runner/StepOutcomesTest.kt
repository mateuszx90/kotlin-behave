package io.mcol.behave.runner

import io.mcol.behave.model.Keyword
import io.mcol.behave.model.Step
import kotlin.test.Test
import kotlin.test.assertEquals

class StepOutcomesTest {
    private val steps = listOf(
        Step(Keyword.GIVEN, "a"),
        Step(Keyword.WHEN, "b"),
        Step(Keyword.THEN, "c"),
    )

    @Test
    fun `passed scenario marks every step passed`() {
        val outcomes = StepOutcomes.derive(steps, ScenarioResult("s", passed = true))
        assertEquals(List(3) { StepStatus.PASSED }, outcomes.map { it.status })
    }

    @Test
    fun `failing step splits passed failed and skipped`() {
        val outcomes = StepOutcomes.derive(steps, ScenarioResult("s", passed = false, error = RuntimeException("x"), failedStep = "b"))
        assertEquals(listOf(StepStatus.PASSED, StepStatus.FAILED, StepStatus.SKIPPED), outcomes.map { it.status })
        assertEquals("x", outcomes[1].errorMessage)
    }

    @Test
    fun `pending step carries no error message`() {
        val outcomes = StepOutcomes.derive(steps, ScenarioResult("s", passed = false, pending = true, failedStep = "c"))
        assertEquals(listOf(StepStatus.PASSED, StepStatus.PASSED, StepStatus.PENDING), outcomes.map { it.status })
        assertEquals(null, outcomes[2].errorMessage)
    }

    @Test
    fun `missing or tag-skipped result skips everything`() {
        assertEquals(List(3) { StepStatus.SKIPPED }, StepOutcomes.derive(steps, null).map { it.status })
        assertEquals(
            List(3) { StepStatus.SKIPPED },
            StepOutcomes.derive(steps, ScenarioResult("s", passed = false, skipped = true)).map { it.status },
        )
    }

    @Test
    fun `an unknown failing step is pinned to the first one`() {
        val outcomes = StepOutcomes.derive(steps, ScenarioResult("s", passed = false, failedStep = "<Before hook>"))
        assertEquals(listOf(StepStatus.FAILED, StepStatus.SKIPPED, StepStatus.SKIPPED), outcomes.map { it.status })
    }
}
