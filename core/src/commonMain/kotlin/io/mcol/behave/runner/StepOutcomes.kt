package io.mcol.behave.runner

import io.mcol.behave.model.Step

/** Per-step verdict derived from a scenario's coarse [ScenarioResult]. */
data class StepOutcome(
    val status: StepStatus,
    val errorMessage: String? = null,
)

enum class StepStatus(val label: String) {
    PASSED("passed"),
    FAILED("failed"),
    SKIPPED("skipped"),
    PENDING("pending"),
}

/**
 * The runner records one verdict per scenario plus the text of the step it stopped at. Reports
 * that want a per-step view (Cucumber JSON, the HTML report) reconstruct it the same way, so the
 * derivation lives here once: steps before the stopping one `passed`, the stopping one carries the
 * scenario's status (and error), everything after it is `skipped`.
 */
object StepOutcomes {
    fun derive(steps: List<Step>, result: ScenarioResult?): List<StepOutcome> {
        if (result == null || result.skipped) return steps.map { StepOutcome(StepStatus.SKIPPED) }
        if (result.passed) return steps.map { StepOutcome(StepStatus.PASSED) }

        val rawIdx = steps.indexOfFirst { it.text == result.failedStep }
        val failIdx = if (rawIdx >= 0) rawIdx else 0
        val failStatus = if (result.pending) StepStatus.PENDING else StepStatus.FAILED
        return steps.mapIndexed { i, _ ->
            when {
                i < failIdx -> StepOutcome(StepStatus.PASSED)
                i == failIdx -> StepOutcome(
                    failStatus,
                    if (failStatus == StepStatus.FAILED) result.error?.message else null,
                )
                else -> StepOutcome(StepStatus.SKIPPED)
            }
        }
    }
}
