package io.mcol.behave.ksp

import com.tschuchort.compiletesting.KotlinCompilation
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Regression coverage for `@StepsMixin` methods whose parameter is a generated data-table
 * row list (`List<XxxRow>`).
 *
 * The mixin-matching key canonicalises parameter types on both sides — the KSP-resolved
 * mixin signature and the generated step signature. For a `List<GeneratedRow>` parameter the
 * two sides must reduce to the SAME string, otherwise the spec fails to recognise the step as
 * inherited and redeclares it as abstract (forcing the user to override a method the mixin
 * already provides). This reproduces the sorban-core `calculatorGraphicRepresentationIs` bug.
 */
class KspMixinDataTableTest {

    @Test
    fun `a data-table step provided by a mixin is inherited, not redeclared`() {
        val outcome = KspTestSupport.compile(
            features = mapOf(
                "board.feature" to
                    """
                    Feature: Board
                        Scenario: x
                            Then board layout is:
                              | cell |
                              | X    |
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

                    @BehaveFeature("board.feature", generateTest = false)
                    class BoardSteps
                    """.trimIndent(),
                ),
            ),
        )

        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        val spec = outcome.generated("BoardStepsSpec")
        // Spec extends the mixin and inherits the data-table step body.
        assertContains(spec, "BoardStepsSpec : BoardMixin")
        assertFalse(
            spec.contains("fun boardLayoutIs"),
            "data-table step provided by the mixin must not be redeclared:\n$spec",
        )
    }
}
