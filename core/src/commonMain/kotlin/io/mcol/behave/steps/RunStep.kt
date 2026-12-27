package io.mcol.behave.steps

import io.mcol.behave.gherkin.StepSignature
import io.mcol.behave.model.Step
import io.mcol.behave.parser.GherkinParser
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.cancellation.CancellationException
import kotlin.reflect.KClass

/**
 * A step definition as a tool shows it.
 *
 * @property text what a step is matched by: `I open {string}`.
 * @property signature the function behind it; null for a definition written by hand.
 * @property owner the class that holds its body: the `@StepsMixin`, or the Steps class where that is
 *   known ([StepTable.expressions]); null when the table cannot tell.
 */
public data class StepExpression(val text: String, val signature: String?, val owner: KClass<*>?)

/** What became of one step; see [runStep]. */
public sealed interface StepResult {
    public data class Passed(val ran: StepExpression) : StepResult

    /** [error] is what the step threw: a failed check, a crash, a value it could not take. */
    public data class Failed(val ran: StepExpression, val error: Throwable) : StepResult

    /** No definition fits. [suggested] is the function KSP would generate for the step. */
    public data class Undefined(val suggested: StepSignature) : StepResult

    /** More than one definition fits, so none ran. A scenario's runner would take the first of [candidates]. */
    public data class Ambiguous(val candidates: List<StepExpression>) : StepResult
}

/** Every step expression of this table, in the order a step is matched against them. */
public fun StepDefinitions<*>.expressions(): List<StepExpression> = entries.map { it.asExpression() }

/** The expressions [step] fits. Nothing runs, and no Steps object is made. */
public fun StepDefinitions<*>.matching(step: Step): List<StepExpression> = entriesFor(step.text).map { it.asExpression() }

/**
 * Runs one step on [on], without a scenario around it: for tools that hold a running system and
 * take steps one at a time.
 *
 * No hooks run, and no time limit is set: both belong to a scenario. Whatever the step throws is
 * the result; only the cancellation of the caller goes on up. One step of a table at a time.
 *
 * @param candidate for a step that came back [StepResult.Ambiguous]: the one of its candidates to run.
 */
public suspend fun <C> StepDefinitions<C>.runStep(step: Step, on: C, candidate: StepExpression? = null): StepResult {
    val fitting = entriesFor(step.text).filter { candidate == null || it.expression == candidate.text }
    if (fitting.size > 1) return StepResult.Ambiguous(fitting.map { it.asExpression() })
    val entry = fitting.singleOrNull() ?: return StepResult.Undefined(suggestSignature(step))
    stepBuilder.ctx = on
    return try {
        bodyOf(entry, step)()
        StepResult.Passed(entry.asExpression())
    } catch (stopped: CancellationException) {
        // A time limit that ran out inside the step is the step's failure; the caller being cancelled is not.
        currentCoroutineContext().ensureActive()
        StepResult.Failed(entry.asExpression(), stopped)
    } catch (thrown: Throwable) {
        StepResult.Failed(entry.asExpression(), thrown)
    }
}

/** [runStep] for a step as text, its table or doc string on the lines below it ([GherkinParser.parseSteps]). */
public suspend fun <C> StepDefinitions<C>.runStep(
    stepText: String,
    on: C,
    candidate: StepExpression? = null,
): StepResult = runStep(oneStep(stepText), on, candidate)

/**
 * The steps of this table whose body is in [mixin], to be run on any object that has it, whichever
 * Steps class the table was made for.
 */
public fun <M : Any> StepDefinitions<*>.sharedBy(mixin: KClass<M>): StepDefinitions<M> {
    @Suppress("UNCHECKED_CAST") // A shared body asks its object for the mixin alone.
    val shared = this as StepDefinitions<M>
    return StepDefinitions(
        factory = { error("the steps of ${mixin.simpleName} have no object of their own: run them with runStep(step, on)") },
        stepBuilder = shared.stepBuilder,
        entries = shared.entries.filter { it.sharedBy == mixin },
        typeRegistry = typeRegistry,
    )
}

/**
 * The function KSP would generate for [step], had it no definition.
 *
 * @param alsoWrittenAs the same step as it stands elsewhere, as text with its keyword; see [StepSignature.of].
 */
public fun suggestSignature(step: Step, alsoWrittenAs: List<String> = emptyList()): StepSignature = StepSignature.of(
    text = step.text,
    alsoWrittenAs = alsoWrittenAs.map { oneStep(it).text },
    hasTable = step.dataTable != null,
    hasDocString = step.docString != null,
)

/** [suggestSignature] for a step as text. */
public fun suggestSignature(stepText: String, alsoWrittenAs: List<String> = emptyList()): StepSignature = suggestSignature(oneStep(stepText), alsoWrittenAs)

/**
 * The step table of one Steps class. KSP lists every one of a compilation in the object it
 * generates for a class with `@StepIndex`, so a tool finds all steps without searching the classpath.
 *
 * @property stepsClass the class that implements the steps.
 * @property spec the interface generated from its feature.
 */
public class StepTable<C : Any>(public val stepsClass: KClass<out C>, public val spec: KClass<C>, definitions: () -> StepDefinitions<C>) {
    /** Read on first use; neither that nor looking through it makes a Steps object. `definitions.factory()` does. */
    public val definitions: StepDefinitions<C> by lazy(definitions)

    /** Every step the class answers, the ones from its mixins included, each with its owner. */
    public fun expressions(): List<StepExpression> = definitions.expressions().map { it.copy(owner = it.owner ?: stepsClass) }
}

private fun oneStep(text: String): Step {
    val steps = GherkinParser.parseSteps(text)
    return requireNotNull(steps.singleOrNull()) { "One step was expected, ${steps.size} were given:\n$text" }
}

private fun StepEntry<*>.asExpression() = StepExpression(expression, signature, sharedBy)
