package io.mcol.behave.steps

import io.mcol.behave.types.Params
import kotlin.reflect.KClass

/** The object a declared step runs on: the Steps object, or for a shared step anything that has its `@StepsMixin`. */
public class StepTarget<T>(public val ctx: T)

/**
 * A definition about to be registered that also says how its function is declared and which
 * `@StepsMixin` its body comes from. The KSP processor writes a `*StepsSpec` with it, so that a
 * table can be listed ([expressions]) and a shared step run on any object with the mixin
 * ([sharedBy]); steps written by hand need neither.
 */
public class DeclaredStep<T> internal constructor(
    private val builder: StepBuilder<T>,
    private val signature: String,
    private val sharedBy: KClass<*>?,
) {
    public fun Given(expr: String, fn: suspend StepTarget<T>.(Params) -> Unit): Unit = register(expr, fn)
    public fun When(expr: String, fn: suspend StepTarget<T>.(Params) -> Unit): Unit = register(expr, fn)
    public fun Then(expr: String, fn: suspend StepTarget<T>.(Params) -> Unit): Unit = register(expr, fn)
    public fun And(expr: String, fn: suspend StepTarget<T>.(Params) -> Unit): Unit = register(expr, fn)
    public fun But(expr: String, fn: suspend StepTarget<T>.(Params) -> Unit): Unit = register(expr, fn)

    private fun register(expr: String, fn: suspend StepTarget<T>.(Params) -> Unit) {
        // Read when the step runs: every scenario has its own object.
        builder.add(StepEntry(expr, { params -> StepTarget(builder.ctx).fn(params) }, signature, sharedBy))
    }
}
