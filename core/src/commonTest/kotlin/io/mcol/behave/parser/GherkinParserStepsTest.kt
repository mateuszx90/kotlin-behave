package io.mcol.behave.parser

import io.mcol.behave.model.Keyword
import io.mcol.behave.model.OutlineRow
import io.mcol.behave.model.Step
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class GherkinParserStepsTest {
    @Test
    fun `steps are read without a feature around them`() {
        assertEquals(
            listOf(Step(Keyword.GIVEN, "a list"), Step(Keyword.AND, "another"), Step(Keyword.WHEN, "I look"), Step(Keyword.BUT, "not twice")),
            GherkinParser.parseSteps("Given a list\n  And another\n\n# a remark\nWhen I look\nBut not twice"),
        )
    }

    @Test
    fun `tables and doc strings belong to the step above them`() {
        val (table, note) = GherkinParser.parseSteps(
            """
            Given the lists:
              | name | shop |
              | A    | null |
            And the note:
              ```json
              # not a remark
              Given not a step
              ```
            """.trimIndent(),
        )
        assertEquals(listOf(mapOf("name" to "A", "shop" to null)), table.dataTable?.rows)
        assertEquals("# not a remark\nGiven not a step", note.docString)
        assertEquals("json", note.docStringContentType)
    }

    @Test
    fun `a line without a keyword is a step that follows the one before it`() {
        assertEquals(listOf(Keyword.WHEN, Keyword.AND), GherkinParser.parseSteps("I look\nI look again").map { it.keyword })
        assertEquals(Keyword.AND, GherkinParser.parseSteps("I look", after = Step(Keyword.GIVEN, "a list")).single().keyword)
        assertEquals("Whenever I look", GherkinParser.parseSteps("Whenever I look").single().text)
    }

    @Test
    fun `other languages are read as in a feature`() {
        assertEquals(listOf(Step(Keyword.WHEN, "patrzę")), GherkinParser.parseSteps("# language: pl\nJeżeli patrzę"))
    }

    @Test
    fun `nothing is nothing`() = assertEquals(emptyList(), GherkinParser.parseSteps("\n  \n# only a remark\n"))

    @Test
    fun `what cannot stand among steps is refused and not left out`() {
        listOf("Feature: x", "Scenario: x", "Examples:", "@wip", "| a |").forEach { line ->
            val refused = assertFailsWith<IllegalArgumentException> { GherkinParser.parseSteps("$line\nGiven a list") }
            assertTrue(line in refused.message.orEmpty(), refused.message)
        }
    }

    @Test
    fun `a scenario made of an Examples row says which one`() {
        val feature = GherkinParser.parse(
            """
            Feature: x
              Scenario: plain [really]
                Given a list
              Scenario Outline: names
                Given "<name>"
                Examples:
                  | name |
                  | A    |
                  | B    |
                @more
                Examples:
                  | name |
                  | C    |
              Scenario Outline: others
                Given "<name>"
                Examples:
                  | name |
                  | D    |
            """.trimIndent(),
        )
        assertEquals(
            listOf(null, OutlineRow("names", 1), OutlineRow("names", 2), OutlineRow("names", 3), OutlineRow("others", 1)),
            feature.scenarios.map { it.outlineRow },
        )
    }
}
