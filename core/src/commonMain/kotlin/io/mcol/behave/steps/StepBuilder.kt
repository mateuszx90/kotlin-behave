package io.mcol.behave.steps

import io.mcol.behave.runner.TagFilter
import io.mcol.behave.runner.matches
import io.mcol.behave.runner.parseTagFilter
import io.mcol.behave.types.Params
import io.mcol.behave.types.TypeRegistry
import kotlin.reflect.KClass

sealed interface Hook<C> {
    /** When non-null, the hook only fires for scenarios whose tags satisfy this expression. */
    val tagFilter: TagFilter?

    /** True when this hook should fire for a scenario carrying [tags] (untagged hooks always do). */
    fun appliesTo(tags: Set<String>): Boolean = tagFilter?.matches(tags) ?: true

    class WithCtx<C>(override val tagFilter: TagFilter?, val block: suspend (C) -> Unit) : Hook<C>
    class WithScenarioAndCtx<C>(override val tagFilter: TagFilter?, val block: suspend (ScenarioInfo, C) -> Unit) : Hook<C>
}

/** The step a Before/AfterStep hook is firing around. */
data class StepInfo(val keyword: String, val text: String)

sealed interface StepHook<C> {
    class WithCtx<C>(val block: suspend (C) -> Unit) : StepHook<C>
    class WithStepAndCtx<C>(val block: suspend (StepInfo, C) -> Unit) : StepHook<C>
}

@Suppress("TooManyFunctions") // A DSL: one short function for each keyword and hook.
class StepBuilder<C>(val factory: () -> C) {
    private var current: Lazy<C> = lazy(LazyThreadSafetyMode.NONE, factory)

    /**
     * The object steps run on. A runner sets a new one for every scenario; until then it is made on
     * first use, so a table can be read ([expressions]) without making a Steps object.
     */
    var ctx: C
        get() = current.value
        set(value) {
            current = lazyOf(value)
        }
    private val entries = mutableListOf<StepEntry<C>>()
    val beforeHooks = mutableListOf<Hook<C>>()
    val afterHooks = mutableListOf<Hook<C>>()

    // Suite-level hooks: run once per feature file. Wired by the Kotest integration
    // (beforeSpec / afterSpec); they take no scenario ctx because no scenario exists yet.
    val beforeAllHooks = mutableListOf<suspend () -> Unit>()
    val afterAllHooks = mutableListOf<suspend () -> Unit>()

    // Step-level hooks: run before/after every step (Background + Scenario). AfterStep always runs.
    val beforeStepHooks = mutableListOf<StepHook<C>>()
    val afterStepHooks = mutableListOf<StepHook<C>>()
    val typeRegistry = TypeRegistry()

    // Before overloads — `Before { }` resolves to the ctx overload with ignored parameter
    fun Before(fn: suspend (C) -> Unit) {
        beforeHooks.add(Hook.WithCtx(null, fn))
    }
    fun Before(fn: suspend (ScenarioInfo, C) -> Unit) {
        beforeHooks.add(Hook.WithScenarioAndCtx(null, fn))
    }

    // Tagged Before — only runs for scenarios matching the tag expression, e.g. Before("@db") { ... }
    fun Before(tagExpression: String, fn: suspend (C) -> Unit) {
        beforeHooks.add(Hook.WithCtx(parseTagFilter(tagExpression), fn))
    }
    fun Before(tagExpression: String, fn: suspend (ScenarioInfo, C) -> Unit) {
        beforeHooks.add(Hook.WithScenarioAndCtx(parseTagFilter(tagExpression), fn))
    }

    // After overloads
    fun After(fn: suspend (C) -> Unit) {
        afterHooks.add(Hook.WithCtx(null, fn))
    }
    fun After(fn: suspend (ScenarioInfo, C) -> Unit) {
        afterHooks.add(Hook.WithScenarioAndCtx(null, fn))
    }

    // Tagged After — only runs for scenarios matching the tag expression, e.g. After("@db") { ... }
    fun After(tagExpression: String, fn: suspend (C) -> Unit) {
        afterHooks.add(Hook.WithCtx(parseTagFilter(tagExpression), fn))
    }
    fun After(tagExpression: String, fn: suspend (ScenarioInfo, C) -> Unit) {
        afterHooks.add(Hook.WithScenarioAndCtx(parseTagFilter(tagExpression), fn))
    }

    // Suite-level — run once before the first / after the last scenario of the feature.
    fun BeforeAll(fn: suspend () -> Unit) {
        beforeAllHooks.add(fn)
    }
    fun AfterAll(fn: suspend () -> Unit) {
        afterAllHooks.add(fn)
    }

    // Step-level — run around every step. `BeforeStep { }` resolves to the ctx-only overload.
    fun BeforeStep(fn: suspend (C) -> Unit) {
        beforeStepHooks.add(StepHook.WithCtx(fn))
    }
    fun BeforeStep(fn: suspend (StepInfo, C) -> Unit) {
        beforeStepHooks.add(StepHook.WithStepAndCtx(fn))
    }
    fun AfterStep(fn: suspend (C) -> Unit) {
        afterStepHooks.add(StepHook.WithCtx(fn))
    }
    fun AfterStep(fn: suspend (StepInfo, C) -> Unit) {
        afterStepHooks.add(StepHook.WithStepAndCtx(fn))
    }

    public fun Given(expr: String, fn: suspend (Params) -> Unit) = register(expr, fn)
    public fun When(expr: String, fn: suspend (Params) -> Unit) = register(expr, fn)
    public fun Then(expr: String, fn: suspend (Params) -> Unit) = register(expr, fn)
    public fun And(expr: String, fn: suspend (Params) -> Unit) = register(expr, fn)
    public fun But(expr: String, fn: suspend (Params) -> Unit) = register(expr, fn)

    /**
     * A step whose generated function is `suspend fun` [function]: `iOpen(string: String)`.
     * For the KSP processor, see [DeclaredStep].
     */
    public fun step(function: String): DeclaredStep<C> = DeclaredStep(this, "suspend fun $function", sharedBy = null)

    /** The same for a step whose body is in [mixin]. */
    @Suppress("UNCHECKED_CAST") // A shared body asks its object for the mixin alone, and the entries are erased.
    public fun <M : Any> step(function: String, mixin: KClass<M>): DeclaredStep<M> =
        DeclaredStep(this as StepBuilder<M>, "suspend fun $function", sharedBy = mixin)

    fun pending(message: String = "Step is pending"): Nothing = throw PendingException(message)

    inline fun <reified T> parameterType(name: String, pattern: String, noinline convert: (String) -> T) {
        typeRegistry.register(name, pattern, convert as (String) -> Any)
    }

    inline fun <reified T> parameterType(name: String, noinline convert: (Map<String, String?>) -> T) {
        typeRegistry.registerTableType(name, convert as (Map<String, String?>) -> Any)
    }

    private fun register(expr: String, fn: suspend (Params) -> Unit) {
        entries.add(StepEntry(expr, fn))
    }

    internal fun add(entry: StepEntry<C>) {
        entries.add(entry)
    }

    internal fun build(): StepDefinitions<C> = StepDefinitions(factory, this, entries.toList(), typeRegistry)
}

fun <C> steps(factory: () -> C, block: StepBuilder<C>.() -> Unit): StepDefinitions<C> {
    val builder = StepBuilder(factory)
    builder.block()
    return builder.build()
}
