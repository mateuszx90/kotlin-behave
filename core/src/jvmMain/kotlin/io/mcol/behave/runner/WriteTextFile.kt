package io.mcol.behave.runner

import java.io.File
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

internal actual fun writeTextFile(path: String, content: String): Boolean {
    val file = File(path)
    file.parentFile?.mkdirs()
    file.writeText(content)
    return true
}

internal actual fun currentTimestamp(): String? = ZonedDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss zzz"))
