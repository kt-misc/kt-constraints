package io.github.gciatto.ktconstraints.solve.auto

internal actual fun benchmarkEnvironment(name: String): String? = System.getenv(name)

internal actual fun benchmarkDiscovery(): Boolean = false
