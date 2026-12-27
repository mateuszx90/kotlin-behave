package io.mcol.behave.junit4

import java.util.concurrent.LinkedBlockingQueue
import kotlin.coroutines.Continuation
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.startCoroutine

/**
 * Runs a suspend [block] to completion on the calling thread and returns its result.
 *
 * The stdlib-only stand-in for `kotlinx.coroutines.runBlocking`. The adapter deliberately has no
 * compile-time dependency on kotlinx-coroutines: Android projects routinely pin the coroutines
 * version (`strictly`), and a runner compiled against a newer one dies on the device with a
 * `NoSuchMethodError` before the first scenario. The bridge is a single-threaded event loop —
 * every resumption, wherever it comes from (`delay`, an HTTP callback, the main thread), is queued
 * and executed here, so step bodies always run on the thread JUnit called us on, exactly as
 * `runBlocking` guarantees. kotlinx primitives inside the steps keep working: they only need a
 * [ContinuationInterceptor] in the context, which this provides.
 */
internal fun <T> runSuspendBlocking(block: suspend () -> T): T {
    val loop = ThreadConfinedLoop()
    var outcome: Result<T>? = null
    block.startCoroutine(
        Continuation(loop) { result ->
            outcome = result
            loop.wakeUp()
        },
    )
    while (true) {
        outcome?.let { return it.getOrThrow() }
        loop.runNext()
    }
}

/** Queue of resumptions drained by the thread that created it. */
private class ThreadConfinedLoop : ContinuationInterceptor {
    private val queue = LinkedBlockingQueue<Runnable>()

    override val key: CoroutineContext.Key<*> get() = ContinuationInterceptor

    override fun <T> interceptContinuation(continuation: Continuation<T>): Continuation<T> = object : Continuation<T> {
        override val context: CoroutineContext get() = continuation.context

        override fun resumeWith(result: Result<T>) {
            queue.put(Runnable { continuation.resumeWith(result) })
        }
    }

    fun runNext() = queue.take().run()

    /** Unblocks [runNext] so the caller notices a completed outcome. */
    fun wakeUp() = queue.put(Runnable {})
}
