package io.mcol.behave.runner

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import platform.posix.getenv

/**
 * Kotlin/Native has no system properties, so a property is read from the environment under its
 * upper-cased, underscore-separated name: `behave.report.dir` → `BEHAVE_REPORT_DIR`. The Gradle
 * plugin sets that variable on every `KotlinNativeTest` task (KGP forwards it into the simulator
 * process), which is how the native runs get a per-task report directory like the JVM ones.
 */
@OptIn(ExperimentalForeignApi::class)
internal actual fun getSystemProperty(key: String): String? = getenv(environmentName(key))?.toKString()

internal fun environmentName(key: String): String = key.uppercase().replace('.', '_').replace('-', '_')
