package io.mcol.behave.runner

/** JS has no `runBlocking`; the Kotest flavour is the one to use there. */
internal actual fun runBlockingScenario(block: suspend () -> Unit): Unit = throw UnsupportedOperationException(NOT_ON_JS)

private const val NOT_ON_JS = "The kotlin-test flavour of kotlin-behave is not available on Kotlin/JS — use the Kotest flavour"
