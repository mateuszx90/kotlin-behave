package io.mcol.behave.runner

import kotlinx.cinterop.ExperimentalForeignApi
import platform.posix.mkdir

@OptIn(ExperimentalForeignApi::class)
internal actual fun makeDirectory(path: String) {
    mkdir(path, 0x1FFu.toUShort())
}
