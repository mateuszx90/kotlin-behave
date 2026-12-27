package io.mcol.behave.runner

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fwrite

@OptIn(ExperimentalForeignApi::class)
internal actual fun writeTextFile(path: String, content: String): Boolean {
    // mkdir -p: create every ancestor; an existing directory just makes mkdir return -1.
    val segments = path.split('/').dropLast(1)
    var current = if (path.startsWith("/")) "" else "."
    for (segment in segments) {
        if (segment.isEmpty()) continue
        current = "$current/$segment"
        makeDirectory(current)
    }
    val file = fopen(path, "w") ?: return false
    try {
        val bytes = content.encodeToByteArray()
        if (bytes.isNotEmpty()) {
            bytes.usePinned { pinned ->
                fwrite(pinned.addressOf(0), 1.convert(), bytes.size.convert(), file)
            }
        }
    } finally {
        fclose(file)
    }
    return true
}

internal actual fun currentTimestamp(): String? = null

/**
 * posix `mkdir` with mode `0777` (umask applies). Per platform because `mode_t` is 16-bit on
 * Apple and 32-bit on Linux, so the commonized signature is not callable from shared native code.
 */
internal expect fun makeDirectory(path: String)
