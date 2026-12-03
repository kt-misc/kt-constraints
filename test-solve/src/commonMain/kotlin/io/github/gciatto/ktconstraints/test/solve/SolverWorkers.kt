package io.github.gciatto.ktconstraints.test.solve

/** Waits for observable dedicated engine threads to exit after cancellation and solver closure. */
internal expect suspend fun awaitSolverWorkers(engine: String)
