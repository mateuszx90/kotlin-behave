package io.mcol.behave.steps

import io.mcol.behave.model.Step
import io.mcol.behave.parser.GherkinParser
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class RunStepTest {
    private interface Greets {
        val said: MutableList<String>
        fun greet(name: String) = said.add("hello $name")
    }

    private class Lists : Greets {
        override val said = mutableListOf<String>()
    }

    /** Has the shared step, and nothing to do with [Lists]. */
    private class Other : Greets {
        override val said = mutableListOf<String>()
    }

    private var made = 0

    private fun definitions() = steps({
        made++
        Lists()
    }) {
        step("iAdd(string: String, int: Int)").When("I add {string} {int} times") { params ->
            ctx.said += "${params.get<String>(0)} x ${params.get<Int>(1) + 1}"
        }
        step("iGreet(string: String)", Greets::class).When("I greet {string}") { params -> ctx.greet(params[0]) }
        Then("it breaks") { throw AssertionError("not so") }
        When("I open {string}") { ctx.said += "string" }
        When("I open {word}") { ctx.said += "word" }
        Given("the lists:") { params -> ctx.said += params.dataTable!!.column("name").joinToString() }
        Given("the note:") { params -> ctx.said += params.docString!! }
        Then("it takes too long") { withTimeout(10) { delay(1_000) } }
    }

    private fun one(text: String): Step = GherkinParser.parseSteps(text).single()

    @Test
    fun `a step runs on the object it is given with its values converted`() = runTest {
        val mine = Lists()
        val result = definitions().runStep("When I add \"Milk\" 2 times", on = mine)
        assertEquals("I add {string} {int} times", assertIs<StepResult.Passed>(result).ran.text)
        assertEquals(listOf("Milk x 3"), mine.said)
    }

    @Test
    fun `looking through a table makes no steps object`() = runTest {
        val definitions = definitions()
        definitions.expressions()
        definitions.matching(one("I greet \"Ala\""))
        definitions.runStep("I greet \"Ala\"", on = Lists())
        assertEquals(0, made)
    }

    @Test
    fun `a table and a doc string reach the step`() = runTest {
        val mine = Lists()
        definitions().runStep("Given the lists:\n  | name |\n  | A    |\n  | B    |", on = mine)
        definitions().runStep("Given the note:\n  \"\"\"\n  two\n    lines\n  \"\"\"", on = mine)
        assertEquals(listOf("A, B", "two\n  lines"), mine.said)
    }

    @Test
    fun `what a step throws is the answer`() = runTest {
        val failed = assertIs<StepResult.Failed>(definitions().runStep("Then it breaks", on = Lists()))
        assertEquals("not so", failed.error.message)
    }

    @Test
    fun `a time limit inside a step fails the step and not the caller`() = runTest {
        assertIs<StepResult.Failed>(definitions().runStep("Then it takes too long", on = Lists()))
    }

    @Test
    fun `a value the step cannot take fails it`() = runTest {
        assertIs<StepResult.Failed>(definitions().runStep("When I add \"Milk\" 99999999999 times", on = Lists()))
    }

    @Test
    fun `a step nobody defined comes back with what to write`() = runTest {
        val undefined = assertIs<StepResult.Undefined>(definitions().runStep("When I remove \"Milk\"", on = Lists()))
        assertEquals("suspend fun iRemove(string: String)", undefined.suggested.kotlin)
        assertEquals("I remove {string}", undefined.suggested.expression)
    }

    @Test
    fun `a step that fits two definitions does not run and names both`() = runTest {
        val mine = Lists()
        val ambiguous = assertIs<StepResult.Ambiguous>(definitions().runStep("When I open \"Weekend\"", on = mine))
        assertEquals(listOf("I open {string}", "I open {word}"), ambiguous.candidates.map { it.text })
        assertEquals(emptyList(), mine.said)
    }

    @Test
    fun `one of two candidates can be named to run`() = runTest {
        val step = "When I open \"Weekend\""
        val second = assertIs<StepResult.Ambiguous>(definitions().runStep(step, on = Lists())).candidates.last()
        val passed = assertIs<StepResult.Passed>(definitions().runStep(step, on = Lists(), candidate = second))
        assertEquals("I open {word}", passed.ran.text)
    }

    @Test
    fun `an expression says whose it is and how it is declared`() {
        val (own, shared, byHand) = definitions().expressions()
        assertEquals("suspend fun iAdd(string: String, int: Int)", own.signature)
        assertEquals(null, own.owner)
        assertEquals<Any?>(Greets::class, shared.owner)
        assertEquals(null, byHand.signature)
    }

    @Test
    fun `the steps of a mixin run on anything that has the mixin`() = runTest {
        val other = Other()
        val shared = definitions().sharedBy(Greets::class)
        assertEquals(listOf("I greet {string}"), shared.expressions().map { it.text })
        assertIs<StepResult.Passed>(shared.runStep("When I greet \"Ala\"", on = other))
        assertEquals(listOf("hello Ala"), other.said)
    }

    @Test
    fun `a table of a steps class names that class as the owner of its own steps`() {
        val table = StepTable(Lists::class, Lists::class) { definitions() }
        assertEquals(listOf(Lists::class, Greets::class), table.expressions().take(2).map { it.owner })
    }

    @Test
    fun `a suggestion counts the table and the doc string`() {
        assertEquals("suspend fun theLists(rows: List<TheListsRow>)", suggestSignature(one("Given the lists:\n| name |\n| A |")).kotlin)
        assertEquals("suspend fun theNote(docString: String)", suggestSignature(one("Given the note:\n\"\"\"\nx\n\"\"\"")).kotlin)
        assertEquals("I open {}", suggestSignature("When I open <name>", alsoWrittenAs = listOf("When I open \"A\"")).expression)
    }
}
