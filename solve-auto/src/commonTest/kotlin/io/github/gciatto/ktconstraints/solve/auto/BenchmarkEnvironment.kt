package io.github.gciatto.ktconstraints.solve.auto

/**
 * The environment variable [name] of the test process, or null where unset or unavailable. Kept in test sources: a
 * shared `nativeMain` in `:test-solve` fails metadata compilation on a KLIB name clash with Kotest's xmlutil `core`.
 */
internal expect fun benchmarkEnvironment(name: String): String?

/** Whether the JS runner is discovering tests rather than executing the recorded run. */
internal expect fun benchmarkDiscovery(): Boolean
