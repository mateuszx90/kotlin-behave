package io.mcol.behave.gherkin

import kotlin.test.Test
import kotlin.test.assertEquals

class StepSignatureTest {
    @Test
    fun `a step with no values is a function with no parameters`() {
        val signature = StepSignature.of("the tray is empty")
        assertEquals("suspend fun theTrayIsEmpty()", signature.kotlin)
        assertEquals("the tray is empty", signature.expression)
    }

    @Test
    fun `values are named after their kind and numbered when there are several`() {
        assertEquals("suspend fun iAdd(string: String)", StepSignature.of("I add \"Milk\"").kotlin)
        assertEquals(
            "suspend fun listsAndShareItemsAtEach(string0: String, string1: String, int: Int, double: Double)",
            StepSignature.of("lists \"A\" and \"B\" share 2 items at 7.50 each").kotlin,
        )
    }

    @Test
    fun `quoted is string and a bare outline variable is word and both are the anonymous placeholder`() {
        assertEquals("I open {string}", StepSignature.of("I open \"<name>\"").expression)
        assertEquals("I open {word}", StepSignature.of("I open <name>").expression)
        assertEquals("I open {}", StepSignature.of("I open <name>", alsoWrittenAs = listOf("I open \"Work\"")).expression)
        assertEquals("suspend fun iOpen(name: String)", StepSignature.of("I open <name>").kotlin)
    }

    @Test
    fun `an outline variable takes the type its values were found to have`() {
        val signature = StepSignature.of("I buy <count>", variableTypes = mapOf("count" to "Int"))
        assertEquals("I buy {int}", signature.expression)
        assertEquals("suspend fun iBuy(count: Int)", signature.kotlin)
    }

    @Test
    fun `a table and a doc string come after the values`() {
        assertEquals(
            "suspend fun theListHolds(string: String, rows: List<TheListHoldsRow>, docString: String)",
            StepSignature.of("the list \"A\" holds:", hasTable = true, hasDocString = true).kotlin,
        )
    }

    @Test
    fun `a name that Kotlin would not take is put in backticks`() {
        assertEquals("suspend fun itCosts(`unit price`: String, `in`: String)", StepSignature.of("it costs <unit price> <in>").kotlin)
    }

    @Test
    fun `characters with a meaning in a pattern are escaped in the expression`() {
        assertEquals("""version {double} \(new\)""", StepSignature.of("version 4.6 (new)").expression)
        assertEquals("""is it so\?""", StepSignature.of("is it so?").expression)
    }
}
