package io.mcol.behave.ksp

import com.tschuchort.compiletesting.KotlinCompilation
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * The Kotest flavour carries the feature source inside the generated file by default
 * (`behave.embedFeatures=true` says so explicitly, for JS and Wasm test compilations) and hands it to `FeatureRegistry` before `gherkin(...)` runs, so a test binary without a
 * classpath or a usable working directory never reads the `.feature` file at run time.
 */
class KspEmbedFeaturesTest {

    private val feature =
        """
        Feature: Checkout "fast" path
          Scenario: Pay
            Given I have 5 items in my cart
            When I pay
            Then I see "Thank you, ${'$'}5 saved"
        """.trimIndent()

    private fun compile(options: Map<String, String>) = KspTestSupport.compile(
        features = mapOf("checkout.feature" to feature),
        sources = listOf(
            KspTestSupport.source(
                "CheckoutSteps.kt",
                """
                package gen.checkout

                import io.mcol.behave.annotations.BehaveFeature

                @BehaveFeature("checkout.feature")
                class CheckoutSteps : CheckoutStepsSpec {
                    override suspend fun iHaveItemsInMyCart(int: Int) {}
                    override suspend fun iPay() {}
                    override suspend fun iSee(string: String) {}
                }
                """.trimIndent(),
            ),
        ),
        options = options,
    )

    @Test
    fun `embedFeatures registers the embedded source in the Kotest spec`() {
        val outcome = compile(mapOf("behave.embedFeatures" to "true"))
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        val spec = outcome.generated("CheckoutStepsSpec")

        assertContains(spec, "class CheckoutGherkinTest : FreeSpec({")
        assertContains(
            spec,
            "    io.mcol.behave.runner.FeatureRegistry.register(\"checkout.feature\", \"Feature: Checkout \\\"fast\\\" path\\n",
        )
        assertContains(spec, "saved\\\"\")\n    gherkin(\"checkout.feature\", generatedCheckoutSteps)")
        assertFalse(spec.contains("RunWith"), "still the Kotest flavour:\n$spec")
    }

    @Test
    fun `the source is embedded when the option is not set`() {
        val outcome = compile(emptyMap())
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        assertContains(outcome.generated("CheckoutStepsSpec"), "FeatureRegistry.register(\"checkout.feature\", ")
    }

    @Test
    fun `with embedFeatures off the Kotest spec reads the feature at run time`() {
        val outcome = compile(mapOf("behave.embedFeatures" to "false"))
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        val spec = outcome.generated("CheckoutStepsSpec")

        assertFalse(spec.contains("FeatureRegistry"), "no registry with embedFeatures off:\n$spec")
        assertFalse(spec.contains("Feature: Checkout"), "no embedded text with embedFeatures off:\n$spec")
    }
}
