package io.mcol.behave.ksp

import com.tschuchort.compiletesting.KotlinCompilation
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * `behave.runner=kotlin-test` (what the Gradle plugin sets for Kotlin/Native test compilations)
 * must emit a plain class with one `kotlin.test` `@Test` per scenario, the feature text
 * embedded, and nothing that needs Kotest or JUnit on the classpath.
 */
class KspKotlinTestRunnerTest {

    private val feature =
        """
        Feature: Checkout "fast" path
          Scenario: Pay
            Given I have 5 items in my cart
            When I pay
            Then I see "Thank you, ${'$'}5 saved"

          Scenario: Pay: twice/again [v2]
            When I pay
            Then I see "Thank you, ${'$'}5 saved"

          Scenario Outline: Pay <amount>
            Given I have <amount> items in my cart
            When I pay
            Examples:
              | amount |
              | 1      |
              | 2      |
        """.trimIndent()

    private fun compile(scenarioRunner: Boolean = false) = KspTestSupport.compile(
        features = mapOf("checkout.feature" to feature),
        sources = listOf(
            KspTestSupport.source(
                "CheckoutSteps.kt",
                """
                package gen.checkout

                import io.mcol.behave.annotations.BehaveFeature
                ${if (scenarioRunner) "import io.mcol.behave.steps.ScenarioRunner" else ""}

                @BehaveFeature("checkout.feature")
                class CheckoutSteps : CheckoutStepsSpec${if (scenarioRunner) ", ScenarioRunner" else ""} {
                    ${if (scenarioRunner) "override suspend fun runScenario(ctx: Any, run: suspend () -> Unit) = run()" else ""}
                    override suspend fun iHaveItemsInMyCart(int: Int) {}
                    override suspend fun iPay() {}
                    override suspend fun iSee(string: String) {}
                }
                """.trimIndent(),
            ),
        ),
        options = mapOf("behave.runner" to "kotlin-test"),
    )

    @Test
    fun `kotlin-test runner emits one Test per scenario with the embedded feature`() {
        val outcome = compile()
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        val spec = outcome.generated("CheckoutStepsSpec")

        assertContains(spec, "import kotlin.test.Test")
        assertContains(spec, "import io.mcol.behave.runner.GherkinScenarioTests")
        assertContains(spec, "private val checkoutFeatureText: String =")
        assertContains(spec, "\"Feature: Checkout \\\"fast\\\" path\\n\" +")
        assertContains(spec, "internal val checkoutScenarios = GherkinScenarioTests(")
        assertContains(spec, "    path = \"checkout.feature\",")
        assertContains(spec, "    steps = generatedCheckoutSteps,")
        assertContains(spec, "    featureText = checkoutFeatureText,")
        assertContains(spec, "internal class CheckoutGherkinTest {")
        assertContains(spec, "    fun `Pay`() = checkoutScenarios.runScenarioBlocking(0, \"Pay\")")
        // Characters no backend accepts in an identifier are dropped; the real name is kept for the runtime check.
        assertContains(spec, "    fun `Pay twice again v2`() = checkoutScenarios.runScenarioBlocking(1, \"Pay: twice/again [v2]\")")
        // Scenario Outlines are expanded exactly as the runtime parser expands them.
        assertContains(spec, "runScenarioBlocking(2, ")
        assertContains(spec, "runScenarioBlocking(3, ")
        assertEquals(4, Regex("@Test\n").findAll(spec).count(), "one @Test per scenario:\n$spec")
        assertFalse(spec.contains("FreeSpec"), "no Kotest in the kotlin-test flavour:\n$spec")
        assertFalse(spec.contains("RunWith"), "no JUnit in the kotlin-test flavour:\n$spec")
        assertFalse(spec.contains("runScenario ="), "no per-scenario wrapper without ScenarioRunner")
    }

    @Test
    fun `kotlin-test runner forwards the ScenarioRunner wrapper`() {
        val outcome = compile(scenarioRunner = true)
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        val spec = outcome.generated("CheckoutStepsSpec")
        assertContains(spec, "    runScenario = { ctx, run -> (ctx as ScenarioRunner).runScenario(ctx, run) },")
    }

    @Test
    fun `clashing sanitized names get a numeric suffix`() {
        val used = mutableSetOf<String>()
        assertEquals("Pay now", CodeGenerator.testMethodName("Pay: now", used))
        assertEquals("Pay now 2", CodeGenerator.testMethodName("Pay/now", used))
        assertEquals("Pay now 3", CodeGenerator.testMethodName("Pay, now!", used))
        assertEquals("scenario", CodeGenerator.testMethodName("...", used))
    }
}
