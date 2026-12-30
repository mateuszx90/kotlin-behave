package io.mcol.behave.ksp

import com.tschuchort.compiletesting.KotlinCompilation
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

/**
 * The step bodies, the `ScenarioRunner` and the scenario hooks may all live on a shared base
 * class (in KMP: a `commonTest` class written once for every target) while the `@BehaveFeature`
 * subclass per target only anchors code generation. The processor must look at the whole
 * supertype chain, not just the direct supertypes of the annotated class.
 */
class KspInheritedLifecycleTest {

    private val feature =
        """
        Feature: Checkout
          Scenario: Pay
            Given I have 5 items in my cart
            When I pay
            Then I see "Thank you"
        """.trimIndent()

    private val baseClass = KspTestSupport.source(
        "CommonCheckoutSteps.kt",
        """
        package gen.checkout

        import io.mcol.behave.steps.ScenarioHooks
        import io.mcol.behave.steps.ScenarioInfo
        import io.mcol.behave.steps.ScenarioRunner

        class RecordingRunner : ScenarioRunner {
            override suspend fun runScenario(ctx: Any, run: suspend () -> Unit) = run()
        }

        abstract class CommonCheckoutSteps : ScenarioHooks, ScenarioRunner by RecordingRunner() {
            override suspend fun beforeScenario() {}
            override suspend fun afterScenario(info: ScenarioInfo) {}
            suspend fun iHaveItemsInMyCart(int: Int) {}
            suspend fun iPay() {}
            suspend fun iSee(string: String) {}
        }
        """.trimIndent(),
    )

    private val annotatedSubclass = KspTestSupport.source(
        "CheckoutSteps.kt",
        """
        package gen.checkout

        import io.mcol.behave.annotations.BehaveFeature

        @BehaveFeature("checkout.feature")
        class CheckoutSteps : CommonCheckoutSteps(), CheckoutStepsSpec
        """.trimIndent(),
    )

    private fun compile(options: Map<String, String>) = KspTestSupport.compile(
        features = mapOf("checkout.feature" to feature),
        sources = listOf(baseClass, annotatedSubclass),
        options = options,
    )

    @Test
    fun `kotest flavour forwards a ScenarioRunner inherited from a base class`() {
        val outcome = compile(emptyMap())
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        val spec = outcome.generated("CheckoutStepsSpec")
        assertContains(spec, "(ctx as ScenarioRunner).runScenario(ctx, run)")
    }

    @Test
    fun `junit4 flavour forwards a ScenarioRunner inherited from a base class`() {
        val outcome = compile(mapOf("behave.runner" to "junit4"))
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        val spec = outcome.generated("CheckoutStepsSpec")
        assertContains(spec, "runScenario = { ctx, run -> (ctx as ScenarioRunner).runScenario(ctx, run) },")
    }
}
