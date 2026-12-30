package io.mcol.behave.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Comments and free-text descriptions are noise to a runner but are the substance of a feature file
 * to a reader, so the parser keeps them.
 */
class GherkinParserDescriptionTest {

    @Test
    fun `feature description is the free text under the heading`() {
        val feature = GherkinParser.parse(
            """
            Feature: Checkout
              Customers pay for what is in the cart.
              Anything else is out of scope.

              Scenario: Pays
                Given a cart
            """.trimIndent(),
        )
        assertEquals(
            "Customers pay for what is in the cart.\nAnything else is out of scope.",
            feature.description,
        )
    }

    @Test
    fun `scenario description is the free text between its heading and its first step`() {
        val feature = GherkinParser.parse(
            """
            Feature: Checkout

              Scenario: Pays
                The card is always accepted in this environment.
                Given a cart
                When I pay
            """.trimIndent(),
        )
        assertEquals(
            "The card is always accepted in this environment.",
            feature.scenarios.single().description,
        )
    }

    @Test
    fun `a feature with no description reports an empty one`() {
        val feature = GherkinParser.parse(
            """
            Feature: Bare

              Scenario: Pays
                Given a cart
            """.trimIndent(),
        )
        assertEquals("", feature.description)
        assertEquals("", feature.scenarios.single().description)
    }

    @Test
    fun `comments above the feature are kept`() {
        val feature = GherkinParser.parse(
            """
            # owned by the payments team
            # see ADR-14
            Feature: Checkout

              Scenario: Pays
                Given a cart
            """.trimIndent(),
        )
        assertEquals(listOf("owned by the payments team", "see ADR-14"), feature.comments)
    }

    @Test
    fun `comments above a scenario are kept on that scenario`() {
        val feature = GherkinParser.parse(
            """
            Feature: Checkout

              # flaky on CI, see #42
              Scenario: Pays
                Given a cart
            """.trimIndent(),
        )
        assertEquals(listOf("flaky on CI, see #42"), feature.scenarios.single().comments)
    }

    @Test
    fun `a comment is not mistaken for description`() {
        val feature = GherkinParser.parse(
            """
            Feature: Checkout
              # not description
              Real description.

              Scenario: Pays
                Given a cart
            """.trimIndent(),
        )
        assertEquals("Real description.", feature.description)
        assertEquals(listOf("not description"), feature.comments)
    }

    @Test
    fun `a line after the first step is not treated as description`() {
        val feature = GherkinParser.parse(
            """
            Feature: Checkout

              Scenario: Pays
                Given a cart
                stray line that is not a step
            """.trimIndent(),
        )
        assertEquals("", feature.scenarios.single().description)
        assertEquals(1, feature.scenarios.single().steps.size)
    }

    @Test
    fun `an outline carries its description onto every expanded row`() {
        val feature = GherkinParser.parse(
            """
            Feature: Maths

              Scenario Outline: Adds
                Only whole numbers are supported.
                Given I add <a>

                Examples:
                  | a |
                  | 1 |
                  | 2 |
            """.trimIndent(),
        )
        assertEquals(2, feature.scenarios.size)
        assertTrue(feature.scenarios.all { it.description == "Only whole numbers are supported." })
    }
}
