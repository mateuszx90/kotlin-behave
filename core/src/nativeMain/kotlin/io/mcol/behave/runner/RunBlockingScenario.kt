package io.mcol.behave.runner

import kotlinx.coroutines.runBlocking

internal actual fun runBlockingScenario(block: suspend () -> Unit) {
    runBlocking { block() }
}
