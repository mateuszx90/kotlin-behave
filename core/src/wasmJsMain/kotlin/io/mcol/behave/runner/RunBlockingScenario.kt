package io.mcol.behave.runner

/** wasmJs has no `runBlocking`; the Kotest flavour is the one to use there. */
internal actual fun runBlockingScenario(block: suspend () -> Unit): Unit = throw UnsupportedOperationException(NOT_ON_WASM)

private const val NOT_ON_WASM =
    "The kotlin-test flavour of kotlin-behave is not available on Kotlin/Wasm — use the Kotest flavour"
