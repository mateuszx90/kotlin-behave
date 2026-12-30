package io.mcol.behave.ksp

import com.tschuchort.compiletesting.KotlinCompilation
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Every flavour embeds the feature source, and real feature files reach thousands of lines: the
 * embedded text must not be an expression the compiler has to recurse through line by line.
 */
class KspLargeFeatureTest {

    private val feature = buildString {
        appendLine("Feature: Large")
        repeat(1_500) { i ->
            appendLine("  Scenario: number $i")
            appendLine("    Given a step that is the same in every scenario and only makes the file longer")
        }
    }

    private fun compile(runner: String) = KspTestSupport.compile(
        features = mapOf("large.feature" to feature),
        sources = listOf(
            KspTestSupport.source(
                "LargeSteps.kt",
                """
                package gen.large

                import io.mcol.behave.annotations.BehaveFeature

                @BehaveFeature("large.feature")
                class LargeSteps : LargeStepsSpec {
                    override suspend fun aStepThatIsTheSameInEveryScenarioAndOnlyMakesTheFileLonger() {}
                }
                """.trimIndent(),
            ),
        ),
        options = mapOf("behave.runner" to runner),
    )

    @Test
    fun `a feature of thousands of lines compiles in the Kotest flavour`() {
        val outcome = compile("kotest")
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages.take(2_000))
    }

    @Test
    fun `a feature of thousands of lines compiles in the JUnit 4 flavour`() {
        val outcome = compile("junit4")
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages.take(2_000))
    }

    @Test
    fun `a feature of thousands of lines compiles in the kotlin-test flavour`() {
        val outcome = compile("kotlin-test")
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages.take(2_000))
    }
}
