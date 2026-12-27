package io.mcol.behave.ksp

import com.tschuchort.compiletesting.KotlinCompilation
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A step whose literal text holds a regex character — "4.6," (a number the placeholder rule leaves literal because a
 * comma follows it), a full stop, a question mark — is escaped for the matcher (`4\.6`). That backslash used to reach
 * the generated Kotlin string as it was, so the build failed with "Unsupported escape sequence".
 */
class KspLiteralPunctuationTest {

    private fun stepsSource() = KspTestSupport.source(
        "RatingSteps.kt",
        """
        package gen.rating

        import io.mcol.behave.annotations.BehaveFeature

        @BehaveFeature("rating.feature", generateTest = false)
        class RatingSteps
        """.trimIndent(),
    )

    @Test
    fun `a step with a regex character in its literal text compiles`() {
        val outcome = KspTestSupport.compile(
            features = mapOf(
                "rating.feature" to
                    """
                    Feature: Ratings
                        Scenario: rated
                            Given "Bigos" is rated 4.6, "Rice" rated 2.0 and nothing else.
                            Then is it rated?
                    """.trimIndent(),
            ),
            sources = listOf(stepsSource()),
        )
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
    }
}
