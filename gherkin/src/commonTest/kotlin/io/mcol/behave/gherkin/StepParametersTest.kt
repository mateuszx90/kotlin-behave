package io.mcol.behave.gherkin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StepParametersTest {

    @Test
    fun `a quoted literal is a String parameter carrying its contents`() {
        val params = StepParameters.parse("""I enter username "alice"""")
        assertEquals(StepParameterKind.QUOTED, params.single().kind)
        assertEquals("alice", params.single().name)
        assertEquals("String", params.single().kotlinType)
    }

    @Test
    fun `an outline variable is String when no type is supplied`() {
        val params = StepParameters.parse("I add <a>")
        assertEquals(StepParameterKind.VARIABLE, params.single().kind)
        assertEquals("a", params.single().name)
        assertEquals("String", params.single().kotlinType)
    }

    @Test
    fun `an outline variable takes the supplied type`() {
        assertEquals("Int", StepParameters.parse("I add <a>", mapOf("a" to "Int")).single().kotlinType)
    }

    @Test
    fun `a bare integer literal is an Int parameter`() {
        val params = StepParameters.parse("I tick 42 times")
        assertEquals(StepParameterKind.NUMBER, params.single().kind)
        assertEquals("Int", params.single().kotlinType)
    }

    /** The drift that motivated the extraction: the annotator's copy saw no number in `3.14`. */
    @Test
    fun `a decimal literal is one Double parameter, not two Ints`() {
        val params = StepParameters.parse("I pay 3.14 euro")
        assertEquals(1, params.size)
        assertEquals("Double", params.single().kotlinType)
        assertEquals("3.14", params.single().text)
    }

    @Test
    fun `a variable inside quotes stays part of the string`() {
        val params = StepParameters.parse("""I greet "<name>"""")
        assertEquals(1, params.size)
        assertEquals(StepParameterKind.QUOTED, params.single().kind)
    }

    @Test
    fun `a number inside a quoted literal is not a separate parameter`() {
        val params = StepParameters.parse("""I enter "v1"""")
        assertEquals(1, params.size)
        assertEquals(StepParameterKind.QUOTED, params.single().kind)
    }

    @Test
    fun `parameters come back in the order they appear`() {
        val params = StepParameters.parse("""I add <a> and "b" and 7""")
        assertEquals(listOf("a", "b", "7"), params.map { it.name })
    }

    @Test
    fun `the range points at the token in the original text`() {
        val text = "I add <count> items"
        assertEquals("<count>", text.substring(StepParameters.parse(text).single().range))
    }

    @Test
    fun `a step with no value tokens yields no parameters`() {
        assertTrue(StepParameters.parse("the page is open").isEmpty())
    }

    // ── Typing from an Examples table ───────────────────────────────────────

    private fun outline(vararg rows: String) = buildString {
        appendLine("Scenario Outline: typed")
        appendLine("  When I record <count> and <label>")
        appendLine()
        appendLine("  Examples:")
        appendLine("    | count | label |")
        rows.forEach { appendLine("    $it") }
    }

    @Test
    fun `a numeric column types its variable as Int`() {
        val params = StepParameters.ofScenario(
            "When I record <count> and <label>",
            outline("| 1 | alpha |", "| 2 | beta  |"),
        )
        assertEquals("Int", params.first { it.name == "count" }.kotlinType)
    }

    @Test
    fun `a word column stays String`() {
        val params = StepParameters.ofScenario(
            "When I record <count> and <label>",
            outline("| 1 | alpha |", "| 2 | beta  |"),
        )
        assertEquals("String", params.first { it.name == "label" }.kotlinType)
    }

    @Test
    fun `a column mixing numbers and words stays String`() {
        val params = StepParameters.ofScenario(
            "When I record <count> and <label>",
            outline("| 1 | alpha |", "| abc | beta |"),
        )
        assertEquals("String", params.first { it.name == "count" }.kotlinType)
    }

    @Test
    fun `a variable with no matching column stays String`() {
        val params = StepParameters.ofScenario("When I record <missing>", outline("| 1 | alpha |"))
        assertEquals("String", params.single().kotlinType)
    }

    @Test
    fun `types can be inferred from already parsed rows`() {
        val params = StepParameters.ofRows(
            "I add <a> and <b>",
            listOf(mapOf("a" to "1", "b" to "true"), mapOf("a" to "5", "b" to "false")),
        )
        assertEquals("Int", params.first { it.name == "a" }.kotlinType)
        assertEquals("Boolean", params.first { it.name == "b" }.kotlinType)
    }

    // ── GherkinExamples ─────────────────────────────────────────────────────

    @Test
    fun `column values are read in row order`() {
        val values = GherkinExamples.columnValues(outline("| 1 | alpha |", "| 2 | beta |"), "count")
        assertEquals(listOf("1", "2"), values)
    }

    @Test
    fun `an unknown column has no values`() {
        assertTrue(GherkinExamples.columnValues(outline("| 1 | alpha |"), "nope").isEmpty())
    }

    @Test
    fun `content after the table ends the block`() {
        val text = """
            Scenario Outline: typed
              Examples:
                | count |
                | 1     |

              Scenario: another
                | 99 |
        """.trimIndent()
        assertEquals(listOf("1"), GherkinExamples.columnValues(text, "count"))
    }
}
