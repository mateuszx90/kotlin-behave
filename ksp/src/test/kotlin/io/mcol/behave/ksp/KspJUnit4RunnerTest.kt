package io.mcol.behave.ksp

import com.tschuchort.compiletesting.KotlinCompilation
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * `behave.runner=junit4` (what the Gradle plugin sets for Android instrumented KSP tasks) must
 * emit a `@RunWith(GherkinJUnit4Runner::class)` test class with the feature text embedded, and
 * nothing that needs Kotest on the classpath.
 */
class KspJUnit4RunnerTest {

    private val feature =
        """
        Feature: Checkout "fast" path
          Scenario: Pay
            Given I have 5 items in my cart
            When I pay
            Then I see "Thank you, ${'$'}5 saved"
        """.trimIndent()

    private fun compile(options: Map<String, String>, scenarioRunner: Boolean = false) = KspTestSupport.compile(
        features = mapOf("checkout.feature" to feature),
        sources = listOf(
            KspTestSupport.source(
                "CheckoutSteps.kt",
                if (scenarioRunner) {
                    """
                    package gen.checkout

                    import io.mcol.behave.annotations.BehaveFeature
                    import io.mcol.behave.steps.ScenarioRunner

                    @BehaveFeature("checkout.feature")
                    class CheckoutSteps : CheckoutStepsSpec, ScenarioRunner {
                        override suspend fun runScenario(ctx: Any, run: suspend () -> Unit) = run()
                        override suspend fun iHaveItemsInMyCart(int: Int) {}
                        override suspend fun iPay() {}
                        override suspend fun iSee(string: String) {}
                    }
                    """.trimIndent()
                } else {
                    """
                    package gen.checkout

                    import io.mcol.behave.annotations.BehaveFeature

                    @BehaveFeature("checkout.feature")
                    class CheckoutSteps : CheckoutStepsSpec {
                        override suspend fun iHaveItemsInMyCart(int: Int) {}
                        override suspend fun iPay() {}
                        override suspend fun iSee(string: String) {}
                    }
                    """.trimIndent()
                },
            ),
        ),
        options = options,
    )

    @Test
    fun `junit4 runner emits a RunWith class with the embedded feature and no Kotest imports`() {
        val outcome = compile(mapOf("behave.runner" to "junit4"))
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        val spec = outcome.generated("CheckoutStepsSpec")

        assertContains(spec, "import org.junit.runner.RunWith")
        assertContains(spec, "import io.mcol.behave.junit4.GherkinJUnit4Runner")
        assertContains(spec, "@RunWith(GherkinJUnit4Runner::class)")
        assertContains(spec, "class CheckoutGherkinTest : GherkinJUnit4Test<CheckoutStepsSpec>(")
        assertContains(spec, "path = \"checkout.feature\",")
        assertContains(spec, "steps = generatedCheckoutSteps,")
        assertContains(spec, "featureText = checkoutFeatureText,")
        // Embedded feature source, one literal per line, with quotes and dollars escaped.
        assertContains(spec, "private val checkoutFeatureText: String =")
        assertContains(spec, "\"Feature: Checkout \\\"fast\\\" path\\n\" +")
        // Last line: no newline, no joiner.
        assertContains(spec, "\"    Then I see \\\"Thank you, \\\$5 saved\\\"\"\n")
        assertFalse(spec.contains("FreeSpec"), "no Kotest in the JUnit 4 flavour:\n$spec")
        assertFalse(spec.contains("runScenario ="), "no per-scenario wrapper without ScenarioRunner")
    }

    @Test
    fun `junit4 runner forwards the ScenarioRunner wrapper`() {
        val outcome = compile(options = mapOf("behave.runner" to "junit4"), scenarioRunner = true)
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        val spec = outcome.generated("CheckoutStepsSpec")
        assertContains(spec, "runScenario = { ctx, run -> (ctx as ScenarioRunner).runScenario(ctx, run) },")
    }

    @Test
    fun `the default and an explicit kotest value both emit the FreeSpec flavour`() {
        for (options in listOf(emptyMap(), mapOf("behave.runner" to "kotest"))) {
            val outcome = compile(options)
            assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
            val spec = outcome.generated("CheckoutStepsSpec")
            assertContains(spec, "class CheckoutGherkinTest : FreeSpec({")
            assertFalse(spec.contains("RunWith"), "no JUnit 4 in the Kotest flavour:\n$spec")
        }
    }

    @Test
    fun `an unknown runner value is a compile error naming the accepted values`() {
        val outcome = compile(mapOf("behave.runner" to "testng"))
        assertEquals(KotlinCompilation.ExitCode.COMPILATION_ERROR, outcome.exitCode, outcome.messages)
        assertContains(outcome.messages, "Unknown value 'testng' for KSP option 'behave.runner'")
        assertContains(outcome.messages, "kotest, junit4")
    }
}
