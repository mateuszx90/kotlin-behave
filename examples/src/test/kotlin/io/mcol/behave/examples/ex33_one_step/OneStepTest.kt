/**
 * ## Example 33: One step at a time
 *
 * For tools that keep a system running and take steps one by one (a console, an editor, an AI
 * agent). Tests of a feature do not need any of this.
 *
 * Demonstrates:
 * - `runStep` and its four results
 * - `suggestSignature`: the function KSP would generate for a step nobody has written yet
 * - `GherkinParser.parseSteps`: steps without a `Feature:` around them
 * - `expressions`, `matching`, `sharedBy`: reading a table without making a Steps object
 * - `@StepIndex`: every step table of the module in one generated object
 */
package io.mcol.behave.examples.ex33_one_step

import io.kotest.core.spec.style.FreeSpec
import io.mcol.behave.annotations.StepIndex
import io.mcol.behave.examples.ex18_shared_mixin.AppSession
import io.mcol.behave.examples.ex18_shared_mixin.SessionMixin
import io.mcol.behave.examples.ex18_shared_mixin.generatedProfileSteps
import io.mcol.behave.examples.ex32_quoting.QuotingSteps
import io.mcol.behave.examples.ex32_quoting.generatedQuotingSteps
import io.mcol.behave.parser.GherkinParser
import io.mcol.behave.steps.StepResult
import io.mcol.behave.steps.expressions
import io.mcol.behave.steps.matching
import io.mcol.behave.steps.runStep
import io.mcol.behave.steps.sharedBy
import io.mcol.behave.steps.steps
import io.mcol.behave.steps.suggestSignature
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** KSP generates `object ConsoleStepIndex { val tables: List<StepTable<*>> }` for it. */
@StepIndex
object Console

class OneStepTest :
    FreeSpec({
        "a step runs on the object it is given" {
            val shelter = QuotingSteps()

            val result = generatedQuotingSteps.runStep("Given the shelter has \"Rex\"", on = shelter)

            assertIs<StepResult.Passed>(result)
            assertEquals("the shelter has {}", result.ran.text)
            assertEquals(listOf("Rex"), shelter.animals)
        }

        "what a step throws is its result" {
            val result = generatedQuotingSteps.runStep("When I adopt \"Mia\"", on = QuotingSteps())

            assertIs<StepResult.Failed>(result)
            assertEquals("Mia is not in the shelter", result.error.message)
        }

        "an unknown step comes back with the function to write" {
            val result = generatedQuotingSteps.runStep("When I walk \"Rex\" for 20 minutes", on = QuotingSteps())

            assertIs<StepResult.Undefined>(result)
            assertEquals("suspend fun iWalkForMinutes(string: String, int: Int)", result.suggested.kotlin)
        }

        "a step two definitions fit does not run until one is chosen" {
            val log = mutableListOf<String>()
            val table = steps({ log }) {
                When("I open {string}") { params -> ctx.add("string ${params.get<String>(0)}") }
                When("I open {}") { params -> ctx.add("any ${params.get<String>(0)}") }
            }

            val ambiguous = table.runStep("When I open \"A\"", on = log)

            assertIs<StepResult.Ambiguous>(ambiguous)
            assertEquals(emptyList(), log)
            table.runStep("When I open \"A\"", on = log, candidate = ambiguous.candidates.last())
            assertEquals(listOf("any A"), log)
        }

        "a signature is asked for, not guessed" {
            assertEquals("suspend fun iPick(string: String)", suggestSignature("When I pick \"Rex\"").kotlin)
            assertEquals(
                "suspend fun theFollowingPets(rows: List<TheFollowingPetsRow>)",
                suggestSignature("Given the following pets:\n  | name | breed |\n  | Rex  | boxer |").kotlin,
            )
            // Written bare in an outline as well: the expression has to take both.
            val both = suggestSignature("When I pick \"Rex\"", alsoWrittenAs = listOf("When I pick <name>"))
            assertEquals("I pick {}", both.expression)
        }

        "steps are parsed without a feature around them" {
            val steps = GherkinParser.parseSteps(
                """
                Given the shelter has "Rex"
                When I adopt "Rex"
                the shelter is empty
                """.trimIndent(),
            )
            val shelter = QuotingSteps()

            steps.forEach { assertIs<StepResult.Passed>(generatedQuotingSteps.runStep(it, on = shelter)) }
        }

        "a table can be read and a mixin's steps run on any object that has the mixin" {
            val login = GherkinParser.parseSteps("And I log in as \"alice\"").single()
            val found = generatedProfileSteps.matching(login).single()
            assertEquals("suspend fun iLogInAs(string: String)", found.signature)
            assertEquals(SessionMixin::class, found.owner)

            val app = object : SessionMixin {
                override val session = AppSession().apply { started = true }
            }
            val shared = generatedProfileSteps.sharedBy(SessionMixin::class)
            assertEquals(listOf("the app is started", "I log in as {string}"), shared.expressions().map { it.text })
            assertIs<StepResult.Passed>(shared.runStep(login, on = app))
            assertEquals("alice", app.session.currentUser)
        }

        "the index lists every step table of the module" {
            val table = ConsoleStepIndex.tables.single { it.stepsClass == QuotingSteps::class }
            val adopt = table.expressions().single { it.text == "I adopt {string}" }
            assertEquals(QuotingSteps::class, adopt.owner)
        }
    })
