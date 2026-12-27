package io.mcol.behave.ksp

import com.tschuchort.compiletesting.KotlinCompilation
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * One step written both with a quoted literal and with a bare outline variable: a single method,
 * bound through the anonymous `{}` placeholder so both the quoted scenario text and the unquoted
 * expanded outline row match at run time. Steps written one way only keep their exact placeholder.
 */
class KspMixedQuotingTest {

    @Test
    fun `a step used quoted and as a bare variable binds through the anonymous placeholder`() {
        val outcome = KspTestSupport.compile(
            features = mapOf(
                "login.feature" to
                    """
                    Feature: Login
                        Scenario: literal
                            When user type "a"
                            And user picks "admin"

                        Scenario Outline: variable
                            When user type <login>
                            And user enters <code>
                            Examples:
                                | login | code |
                                | b     | x1   |
                    """.trimIndent(),
            ),
            sources = listOf(
                KspTestSupport.source(
                    "LoginSteps.kt",
                    """
                    package gen.mixed

                    import io.mcol.behave.annotations.BehaveFeature

                    @BehaveFeature("login.feature", generateTest = false)
                    class LoginSteps : LoginStepsSpec {
                        override suspend fun userType(string: String) {}
                        override suspend fun userPicks(string: String) {}
                        override suspend fun userEnters(code: String) {}
                    }
                    """.trimIndent(),
                ),
            ),
        )
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        val spec = outcome.generated("LoginStepsSpec")
        assertContains(spec, "When(\"user type {}\")")
        assertEquals(1, Regex("suspend fun userType\\(").findAll(spec).count(), "one method for both usages")
        // Written one way only: the exact placeholder stays.
        assertContains(spec, "When(\"user picks {string}\")")
        assertContains(spec, "When(\"user enters {word}\")")
        assertFalse(spec.contains("user type {string}"), spec)
    }

    @Test
    fun `the anonymous placeholder keeps its position among typed values and converters`() {
        val outcome = KspTestSupport.compile(
            features = mapOf(
                "order.feature" to
                    """
                    Feature: Order
                        Scenario: literal
                            When client "a" orders 5 boxes of "3x4"

                        Scenario Outline: variable
                            When client <who> orders <count> boxes of <size>
                            Examples:
                                | who | count | size |
                                | b   | 7     | 1x2  |
                    """.trimIndent(),
            ),
            sources = listOf(
                KspTestSupport.source(
                    "OrderSteps.kt",
                    """
                    package gen.order

                    import io.mcol.behave.annotations.BehaveFeature
                    import io.mcol.behave.annotations.Type
                    import io.mcol.behave.annotations.TypeConverter

                    data class Size(val text: String)

                    @TypeConverter
                    fun toSize(text: String): Size = Size(text)

                    @BehaveFeature("order.feature", generateTest = false)
                    class OrderSteps : OrderStepsSpec {
                        override suspend fun clientOrdersBoxesOf(string0: String, int: Int, @Type(Size::class) string1: Size) {}
                    }
                    """.trimIndent(),
                ),
            ),
        )
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        assertContains(outcome.generated("OrderStepsSpec"), "When(\"client {} orders {int} boxes of {}\")")
    }

    @Test
    fun `only the value written both ways becomes anonymous`() {
        val outcome = KspTestSupport.compile(
            features = mapOf(
                "ticks.feature" to
                    """
                    Feature: Ticks
                        Scenario: literal
                            Then the list "Home" shows 1 item for "ann"

                        Scenario Outline: variable
                            Then the list "<list>" shows <count> item for <who>
                            Examples:
                                | list  | count | who |
                                | Party | 2     | bob |
                    """.trimIndent(),
            ),
            sources = listOf(
                KspTestSupport.source(
                    "TicksSteps.kt",
                    """
                    package gen.ticks

                    import io.mcol.behave.annotations.BehaveFeature

                    @BehaveFeature("ticks.feature", generateTest = false)
                    class TicksSteps : TicksStepsSpec {
                        override suspend fun theListShowsItemFor(string0: String, int: Int, string1: String) {}
                    }
                    """.trimIndent(),
                ),
            ),
        )
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        // A list name always comes in quotes and a number never does: both stay strict, so the step
        // cannot start matching text that belongs to another one.
        assertContains(outcome.generated("TicksStepsSpec"), "Then(\"the list {string} shows {int} item for {}\")")
    }

    @Test
    fun `Examples cells that carry the quotes themselves keep a quoted placeholder`() {
        val outcome = KspTestSupport.compile(
            features = mapOf(
                "downloads.feature" to
                    """
                    Feature: Downloads
                        Scenario Outline: a failure names its reason
                            Then the download of "app" failed as <reason>
                            And the mark of "app" is <mark>
                            Examples:
                                | reason         | mark |
                                | "file missing" | red  |
                                | "unreachable"  | grey |
                    """.trimIndent(),
            ),
            sources = listOf(
                KspTestSupport.source(
                    "DownloadsSteps.kt",
                    """
                    package gen.downloads

                    import io.mcol.behave.annotations.BehaveFeature

                    @BehaveFeature("downloads.feature", generateTest = false)
                    class DownloadsSteps : DownloadsStepsSpec {
                        override suspend fun theDownloadOfFailedAs(string: String, reason: String) {}
                        override suspend fun theMarkOfIs(string: String, mark: String) {}
                    }
                    """.trimIndent(),
                ),
            ),
        )
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        val spec = outcome.generated("DownloadsStepsSpec")
        // {word} would stop at the space inside the quotes.
        assertContains(spec, "Then(\"the download of {string} failed as {string}\")")
        assertContains(spec, "Then(\"the mark of {string} is {word}\")")
    }

    @Test
    fun `the plain text of another step is no evidence for a quoted variable`() {
        val outcome = KspTestSupport.compile(
            features = mapOf(
                "amounts.feature" to
                    """
                    Feature: Amounts
                        Scenario Outline: variable
                            Given <n> "<unit>" of milk
                            Examples:
                                | n | unit |
                                | 2 | l    |

                        Scenario: fixed unit
                            Given 250 ml of milk
                    """.trimIndent(),
            ),
            sources = listOf(
                KspTestSupport.source(
                    "AmountsSteps.kt",
                    """
                    package gen.amounts

                    import io.mcol.behave.annotations.BehaveFeature

                    @BehaveFeature("amounts.feature", generateTest = false)
                    class AmountsSteps : AmountsStepsSpec {
                        override suspend fun ofMilk(n: Int, unit: String) {}
                        override suspend fun mlOfMilk(int: Int) {}
                    }
                    """.trimIndent(),
                ),
            ),
        )
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        val spec = outcome.generated("AmountsStepsSpec")
        // {} here would match `250 ml of milk` too and make that step ambiguous.
        assertContains(spec, "Given(\"{int} {string} of milk\")")
        assertContains(spec, "Given(\"{int} ml of milk\")")
    }
}
