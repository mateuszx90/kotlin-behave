package io.mcol.behave.junit4

import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class SuspendBridgeTest {

    @Test
    fun `returns the block's value and rethrows its exception`() {
        assertEquals(42, runSuspendBlocking { 42 })
        val error = assertFailsWith<IllegalStateException> { runSuspendBlocking { error("boom") } }
        assertEquals("boom", error.message)
    }

    @Test
    fun `a resumption from another thread continues on the calling thread`() {
        val caller = Thread.currentThread()
        val (before, after) = runSuspendBlocking {
            val before = Thread.currentThread()
            suspendCoroutine { continuation ->
                thread { continuation.resume(Unit) }
            }
            before to Thread.currentThread()
        }
        assertSame(caller, before)
        assertSame(caller, after, "continuation must be dispatched back to the caller")
    }

    @Test
    fun `kotlinx primitives work inside the block`() {
        val thread = runSuspendBlocking {
            withTimeout(5_000) { delay(10) }
            Thread.currentThread()
        }
        assertSame(Thread.currentThread(), thread)
    }
}
