package io.mcol.behave.ksp

import com.tschuchort.compiletesting.KotlinCompilation
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * With `behave.xctest.swiftDir` the kotlin-test flavour also writes a Swift `XCTestCase` per
 * tagged feature and exports a `<Base>XCTestEntry` for it; untagged features get neither.
 */
class KspXcTestTest {

    private val tagged =
        """
        @e2e
        Feature: Checkout
          Scenario: Pay once
            When I pay
          Scenario: Pay: twice/again [v2]
            When I pay
        """.trimIndent()

    private val untagged =
        """
        Feature: Refund
          Scenario: Refund once
            When I refund
        """.trimIndent()

    private fun compile(swiftDir: File) = KspTestSupport.compile(
        features = mapOf("checkout.feature" to tagged, "refund.feature" to untagged),
        sources = listOf(
            KspTestSupport.source(
                "Steps.kt",
                """
                package gen

                import io.mcol.behave.annotations.BehaveFeature

                @BehaveFeature("checkout.feature")
                class CheckoutSteps : CheckoutStepsSpec {
                    override suspend fun iPay() {}
                }

                @BehaveFeature("refund.feature")
                class RefundSteps : RefundStepsSpec {
                    override suspend fun iRefund() {}
                }
                """.trimIndent(),
            ),
        ),
        options = mapOf(
            "behave.runner" to "kotlin-test",
            "behave.xctest.swiftDir" to swiftDir.absolutePath,
            "behave.xctest.module" to "SharedTests",
        ),
    )

    @Test
    fun `a tagged feature gets a Swift test class and a Kotlin entry`() {
        val swiftDir = Files.createTempDirectory("behave-xctest").toFile()
        val outcome = compile(swiftDir)
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)

        val kotlin = outcome.generated("CheckoutStepsSpec")
        assertContains(kotlin, "object CheckoutXCTestEntry {")
        assertContains(kotlin, "    @kotlin.Throws(Throwable::class)\n    fun runScenario(index: Int) {")

        val swift = File(swiftDir, "CheckoutGherkinTests.swift").readText()
        assertContains(swift, "import XCTest\nimport SharedTests\n")
        assertContains(swift, "final class CheckoutGherkinTests: XCTestCase {")
        assertContains(swift, "        try BehaveXCTestSetup.setUp(self)")
        assertContains(swift, "    /// Scenario: Pay once\n    func test01_payOnce() throws {\n        try CheckoutXCTestEntry.shared.runScenario(index: 0)")
        assertContains(swift, "    func test02_payTwiceAgainV2() throws {\n        try CheckoutXCTestEntry.shared.runScenario(index: 1)")

        assertFalse(File(swiftDir, "RefundGherkinTests.swift").exists(), "untagged feature gets no Swift class")
        assertFalse(outcome.generated("RefundStepsSpec").contains("XCTestEntry"), "untagged feature gets no entry")
    }

    @Test
    fun `swift test names are index-prefixed camel case and unique`() {
        val used = mutableSetOf<String>()
        assertEquals("test01_payOnce", CodeGenerator.swiftTestName(0, "Pay once", used))
        assertEquals("test02_payOnce", CodeGenerator.swiftTestName(1, "Pay once", used))
        assertEquals("test02_payOnce_2", CodeGenerator.swiftTestName(1, "pay, once!", used))
        assertEquals("test03_scenario", CodeGenerator.swiftTestName(2, "...", used))
        assertTrue(CodeGenerator.swiftTestName(3, "Status 401 then 500", used) == "test04_status401Then500")
    }
}
