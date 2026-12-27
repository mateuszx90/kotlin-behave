package io.mcol.behave.ksp

import com.tschuchort.compiletesting.KotlinCompilation
import io.mcol.behave.gherkin.StepSignature
import io.mcol.behave.parser.GherkinParser
import io.mcol.behave.steps.suggestSignature
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What a generated table says about its steps, and the list of all tables a `@StepIndex` class gets. */
class KspStepIndexTest {
    private val lists = """
        Feature: Lists
            Scenario: a
                Given I greet "Ala"
                And I say goodbye
                When I open "Weekend"
    """.trimIndent()

    private val shops = """
        Feature: Shops
            Scenario: b
                Given I greet "Ola"
                When I choose the shop 3
    """.trimIndent()

    private val source = """
        package gen.index

        import io.mcol.behave.annotations.BehaveFeature
        import io.mcol.behave.annotations.StepIndex
        import io.mcol.behave.annotations.StepsMixin

        @StepsMixin
        interface GreetingMixin {
            suspend fun iGreet(string: String) {}
            suspend fun iSayGoodbye() {}
        }

        @BehaveFeature("lists.feature")
        class ListsSteps : ListsStepsSpec {
            override suspend fun iSayGoodbye() {}
            override suspend fun iOpen(string: String) {}
        }

        @BehaveFeature("shops.feature")
        class ShopsSteps : ShopsStepsSpec {
            override suspend fun iChooseTheShop(int: Int) {}
        }
    """.trimIndent()

    private fun compile(source: String) = KspTestSupport.compile(
        features = mapOf("lists.feature" to lists, "shops.feature" to shops),
        sources = listOf(KspTestSupport.source("Steps.kt", source)),
    ).also { assertEquals(KotlinCompilation.ExitCode.OK, it.exitCode, it.messages) }

    @Test
    fun `a table declares its own steps and the ones of a mixin`() {
        val spec = compile(source).generated("ListsStepsSpec")
        assertContains(spec, "step(\"iGreet(string: String)\", gen.index.GreetingMixin::class).Given(\"I greet {string}\")")
        assertContains(spec, "step(\"iOpen(string: String)\").When(\"I open {string}\")")
    }

    @Test
    fun `a mixin step the class overrides is the class's own`() {
        val spec = compile(source).generated("ListsStepsSpec")
        assertContains(spec, "ListsStepsSpec : GreetingMixin")
        assertContains(spec, "step(\"iSayGoodbye()\").Given(\"I say goodbye\")")
    }

    @Test
    fun `an index lists the table of every steps class, in its own file and on request only`() {
        assertNull(compile(source).generatedOrNull("StepIndex"))

        val index = compile("$source\n\n@StepIndex\nprivate object Tool\n").generated("ToolStepIndex")
        assertContains(index, "public object ToolStepIndex")
        assertContains(index, "StepTable(gen.index.ListsSteps::class, gen.index.ListsStepsSpec::class) { gen.index.generatedListsSteps }")
        assertContains(index, "StepTable(gen.index.ShopsSteps::class, gen.index.ShopsStepsSpec::class) { gen.index.generatedShopsSteps }")
    }

    @Test
    fun `a steps class whose runner is written by hand is listed with a table made from its spec`() {
        val quiet = source.replace("@BehaveFeature(\"shops.feature\")", "@BehaveFeature(\"shops.feature\", generateTest = false)")
        val index = compile("$quiet\n\n@StepIndex\nobject Tool\n").generated("ToolStepIndex")
        assertContains(index, "{ gen.index.ShopsStepsSpec.steps { gen.index.ShopsSteps() } }")
    }

    @Test
    fun `a steps class that nobody can make without values is not listed`() {
        val quiet = source.replace("@BehaveFeature(\"shops.feature\")", "@BehaveFeature(\"shops.feature\", generateTest = false)")
            .replace("class ShopsSteps :", "class ShopsSteps(val clock: Int) :")
        val index = compile("$quiet\n\n@StepIndex\nobject Tool\n").generated("ToolStepIndex")
        assertContains(index, "ListsSteps::class")
        assertFalse("ShopsSteps" in index, index)
    }

    /** The promise of `suggestSignature`: the processor and the suggestion cannot say different things about a step. */
    @Test
    fun `what is suggested for a step is what is generated for it`() {
        val feature = """
            Feature: All kinds
                Scenario: plain
                    Given the tray is empty
                    And I move "Milk" to "Dairy"
                    And 2 items cost 7.50 (net)
                    And Ania's NOVA group is "4"
                    And the lists "A" hold:
                        | name | shop |
                        | B    | C    |
                    And the note of "A" is:
                        ${"\"\"\""}
                        hello
                        ${"\"\"\""}
                    And I open "A"

                Scenario Outline: rows
                    Given the box for "<box>" and <word>
                    And I open <word>

                    Examples:
                        | box | word |
                        | a   | x    |
        """.trimIndent()
        val steps = """
            package gen.same

            import io.mcol.behave.annotations.BehaveFeature

            @BehaveFeature("same.feature", generateTest = false)
            class SameSteps
        """.trimIndent()
        val outcome = KspTestSupport.compile(mapOf("same.feature" to feature), listOf(KspTestSupport.source("Same.kt", steps)))
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        val spec = outcome.generated("SameStepsSpec")

        // The steps as the feature has them, the outline's with their <variables>.
        val plain = GherkinParser.parse(feature).scenarios.first().steps
        val templates = GherkinParser.parseSteps("Given the box for \"<box>\" and <word>")
        val suggested = (plain.dropLast(1) + templates).map { suggestSignature(it) } +
            suggestSignature(plain.last(), alsoWrittenAs = listOf("And I open <word>"))
        assertEquals(8, suggested.size)
        suggested.forEach { spec.assertHas(it) }
    }

    private fun String.assertHas(suggested: StepSignature) {
        val declared = replace(Regex("\\s+"), " ").replace("( ", "(").replace(", )", ")")
        assertTrue("public ${suggested.kotlin}" in declared, "${suggested.kotlin} is not declared in\n$this")
        val table = "step(\"${suggested.call}\")"
        assertContains(this, table)
        val expression = suggested.expression.replace("\\", "\\\\")
        assertTrue(lines().any { table in it && "(\"$expression\")" in it }, "$expression is not what matches ${suggested.kotlin} in\n$this")
    }
}
