package io.mcol.behave.gherkin

import kotlin.test.Test
import kotlin.test.assertEquals

class StepParametersTest {

    @Test
    fun `a quoted literal is a QUOTED String param`() {
        val params = StepParameters.ofRows("""I search for "alice"""", emptyList())
        assertEquals(1, params.size)
        assertEquals("alice", params[0].text)
        assertEquals(StepParameterKind.QUOTED, params[0].kind)
        assertEquals("String", params[0].kotlinType)
    }

    @Test
    fun `a bare int literal is a NUMBER Int param`() {
        val params = StepParameters.ofRows("I have 30 words", emptyList())
        assertEquals(1, params.size)
        assertEquals("30", params[0].text)
        assertEquals(StepParameterKind.NUMBER, params[0].kind)
        assertEquals("Int", params[0].kotlinType)
    }

    @Test
    fun `a decimal literal is a NUMBER Double param, not also matched as an int`() {
        val params = StepParameters.ofRows("the price is 12.5", emptyList())
        assertEquals(1, params.size)
        assertEquals("12.5", params[0].text)
        assertEquals("Double", params[0].kotlinType)
    }

    @Test
    fun `a placeholder types from the builtin table`() {
        val params = StepParameters.ofRows("I add {int} items", emptyList())
        assertEquals("int", params[0].text)
        assertEquals("Int", params[0].kotlinType)
        assertEquals(StepParameterKind.QUOTED, params[0].kind)
    }

    @Test
    fun `an outline variable is VARIABLE and typed from the rows sharing this step's shape`() {
        val params = StepParameters.ofRows(
            "I add <a> and <b>",
            listOf(mapOf("a" to "1", "b" to "2"), mapOf("a" to "5", "b" to "5")),
        )
        val byName = params.associateBy { it.text }
        assertEquals(StepParameterKind.VARIABLE, byName.getValue("a").kind)
        assertEquals("Int", byName.getValue("a").kotlinType)
        assertEquals("Int", byName.getValue("b").kotlinType)
    }

    @Test
    fun `an outline variable with no rows to infer from defaults to String`() {
        val params = StepParameters.ofRows("I greet <name>", emptyList())
        assertEquals("String", params[0].kotlinType)
    }

    @Test
    fun `a quoted variable reference is named after the variable, not the surrounding quotes`() {
        val params = StepParameters.ofRows(
            """the file is "<path>"""",
            listOf(mapOf("path" to "a.feature")),
        )
        assertEquals("path", params[0].text)
        assertEquals(StepParameterKind.QUOTED, params[0].kind)
    }

    @Test
    fun `a number literal inside quotes is not also scanned as a NUMBER token`() {
        val params = StepParameters.ofRows("""I search for "30"""", emptyList())
        assertEquals(1, params.size)
        assertEquals(StepParameterKind.QUOTED, params[0].kind)
    }

    @Test
    fun `two tokens with the same text get disambiguated names`() {
        val params = StepParameters.ofRows("""I search for "alice" and "alice"""", emptyList())
        assertEquals(listOf("alice0", "alice1"), params.map { it.name })
    }

    @Test
    fun `a step with no dynamic tokens has no parameters`() {
        assertEquals(emptyList(), StepParameters.ofRows("the list is empty", emptyList()))
    }
}
