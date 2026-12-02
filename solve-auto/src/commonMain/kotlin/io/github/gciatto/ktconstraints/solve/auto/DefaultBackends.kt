package io.github.gciatto.ktconstraints.solve.auto

import io.github.gciatto.ktconstraints.solve.spi.SolverBackend

/**
 * Bundled routes in registration order, used for ties and unmeasured classes. [AutoBackend.load] additionally
 * applies the per-class preferences recorded in benchmarks.md on 2026-12-02:
 * - JVM: CP-SAT, Choco, Kotlin, ojAlgo, Z3, SCIP, HiGHS (60 s backend limit), then MiniZinc engines when configured;
 * - JS: Kotlin, HiGHS Wasm, MiniZinc's Node CLI route when configured, then Z3 Wasm;
 * - Native: Kotlin, HiGHS and Z3 C APIs, then MiniZinc engines when configured (Linux and macOS only).
 * Missing runtimes remain subject to availability checks. Floating-point real routes require numeric tolerance
 * regardless of their measured position. Node evidence does not change browser selection.
 */
internal expect object DefaultBackends {
    /** Loads bundled routes in registration order; closeable ones own asynchronously loaded runtimes. */
    suspend fun load(): List<SolverBackend>
}
