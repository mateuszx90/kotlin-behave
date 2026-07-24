package io.mcol.behave.ksp

import com.tschuchort.compiletesting.KotlinCompilation
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Regression coverage for a `@StepsMixin` step whose parameter is `@Type`-converted to a custom
 * type (e.g. an enum): `@Type(Item::class) piece: Item`.
 *
 * The mixin-matching key canonicalises the mixin method's parameter types to SIMPLE names
 * (`Item`), but the generated step's converted parameter type was carried as the FULLY-QUALIFIED
 * name (`io.mcol.demo.Item`). The two never matched, so a step provided by the mixin was NOT
 * recognised as inherited — and when the same step text appears in 2+ feature files (as in the
 * Tetris `the active piece "SQUARE" at column 1 row 0` step) the processor wrongly reports it as
 * undeclared divergence and fails the build. Both sides must reduce to the same simple name.
 */
class KspMixinTypeParamTest {

    @Test
    fun `a mixin step with a Type-converted enum param is inherited across features`() {
        val outcome = KspTestSupport.compile(
            features = mapOf(
                "one.feature" to
                    """
                    Feature: One
                        Scenario: a
                            Given the active piece "SQUARE" at column 1 row 0
                    """.trimIndent(),
                "two.feature" to
                    """
                    Feature: Two
                        Scenario: b
                            Given the active piece "LINE" at column 2 row 3
                    """.trimIndent(),
            ),
            sources = listOf(
                KspTestSupport.source(
                    "Mixin.kt",
                    """
                    package gen.demo

                    import io.mcol.behave.annotations.BehaveFeature
                    import io.mcol.behave.annotations.StepsMixin
                    import io.mcol.behave.annotations.Type
                    import io.mcol.behave.annotations.TypeConverter

                    enum class Item { SQUARE, LINE }

                    @TypeConverter
                    fun toItem(string: String): Item = Item.valueOf(string.uppercase())

                    @StepsMixin
                    interface BoardMixin {
                        suspend fun theActivePieceAtColumnRow(@Type(Item::class) string: Item, int0: Int, int1: Int) {}
                    }

                    @BehaveFeature("one.feature", generateTest = false)
                    class OneSteps : BoardMixin

                    @BehaveFeature("two.feature", generateTest = false)
                    class TwoSteps : BoardMixin
                    """.trimIndent(),
                ),
            ),
        )

        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        // The step is inherited from the mixin — the spec extends it and does NOT redeclare the step
        // (which would also trip the cross-feature divergence guard).
        val specOne = outcome.generated("OneStepsSpec")
        assertContains(specOne, "OneStepsSpec : BoardMixin")
        assertFalse(
            specOne.contains("fun theActivePieceAtColumnRow"),
            "mixin-provided @Type step must not be redeclared in the spec:\n$specOne",
        )
    }
}
