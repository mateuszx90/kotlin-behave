package io.mcol.behave.ksp

import com.tschuchort.compiletesting.KotlinCompilation
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

/**
 * Regression coverage for the SAME generated data-table row class being emitted by two
 * feature files.
 *
 * When two `@BehaveFeature` classes in the same package share a data-table step through a
 * `@StepsMixin` (so the step method itself is inherited, not redeclared — see
 * [KspMixinDataTableTest]), each generated `*StepsSpec` still independently emits the row
 * data class the step's `List<XxxRow>` parameter refers to. Both land in the same package →
 * `Redeclaration: data class XxxRow` and the module fails to compile. This reproduces the
 * sorban-core `CalculatorGraphicRepresentationForColumnIsRow` clash across
 * `sorban_multi_column.feature` and `sorban_dynamic_representation.feature`.
 *
 * The processor must emit each identical row class exactly once across all features sharing it.
 */
class KspSharedRowClassTest {

    @Test
    fun `a shared data-table row class is emitted by only one feature spec`() {
        val outcome = KspTestSupport.compile(
            features = mapOf(
                "one.feature" to
                    """
                    Feature: One
                        Scenario: a
                            Then board layout is:
                              | cell |
                              | X    |
                    """.trimIndent(),
                "two.feature" to
                    """
                    Feature: Two
                        Scenario: b
                            Then board layout is:
                              | cell |
                              | 0    |
                    """.trimIndent(),
            ),
            sources = listOf(
                KspTestSupport.source(
                    "Mixin.kt",
                    """
                    package gen.mixin

                    import io.mcol.behave.annotations.BehaveFeature
                    import io.mcol.behave.annotations.StepsMixin

                    @StepsMixin
                    interface BoardMixin {
                        suspend fun boardLayoutIs(rows: List<BoardLayoutIsRow>) {}
                    }

                    @BehaveFeature("one.feature", generateTest = false)
                    class OneSteps

                    @BehaveFeature("two.feature", generateTest = false)
                    class TwoSteps
                    """.trimIndent(),
                ),
            ),
        )

        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)

        val specOne = outcome.generated("OneStepsSpec")
        val specTwo = outcome.generated("TwoStepsSpec")
        // Exactly one of the two specs declares the row class; the other just references it
        // (same package, no import needed).
        val declarations = listOf(specOne, specTwo)
            .count { it.contains("data class BoardLayoutIsRow") }
        assertEquals(
            1,
            declarations,
            "row class must be declared exactly once, not per-feature:\nONE:\n$specOne\nTWO:\n$specTwo",
        )
        // Both specs still extend the mixin and use the row class.
        assertContains(specOne, "OneStepsSpec : BoardMixin")
        assertContains(specTwo, "TwoStepsSpec : BoardMixin")
    }
}
