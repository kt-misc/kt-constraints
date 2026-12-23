package io.github.gciatto.ktconstraints.solve.auto

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import platform.posix.getenv

@OptIn(ExperimentalForeignApi::class)
internal actual fun benchmarkEnvironment(name: String): String? = getenv(name)?.toKString()

internal actual fun benchmarkDiscovery(): Boolean = false
