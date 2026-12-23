package io.github.gciatto.ktconstraints.solve.auto

import io.github.gciatto.ktconstraints.solve.choco.ChocoBackend
import io.github.gciatto.ktconstraints.solve.cpsat.CpSatBackend
import io.github.gciatto.ktconstraints.solve.highs.HighsDirectBackend
import io.github.gciatto.ktconstraints.solve.kotlin.KotlinBackend
import io.github.gciatto.ktconstraints.solve.minizinc.MiniZincBackend
import io.github.gciatto.ktconstraints.solve.minizinc.MiniZincEngine
import io.github.gciatto.ktconstraints.solve.mip.OrToolsMipBackend
import io.github.gciatto.ktconstraints.solve.ojalgo.OjAlgoBackend
import io.github.gciatto.ktconstraints.solve.spi.SolverBackend
import io.github.gciatto.ktconstraints.solve.z3.Z3Backend

/** JVM routes. */
internal actual object DefaultBackends {
    private const val HIGHS_LIMIT_MILLIS = 60_000L

    /** CP-SAT, Choco, Kotlin, ojAlgo, Z3, SCIP, HiGHS, then MiniZinc's engines when `MINIZINC_EXECUTABLE` is set. */
    actual suspend fun load(): List<SolverBackend> {
        val miniZinc = System.getenv("MINIZINC_EXECUTABLE")
        val backends: List<SolverBackend> =
            listOf(
                CpSatBackend(),
                ChocoBackend(),
                KotlinBackend(),
                OjAlgoBackend(),
                Z3Backend(),
                OrToolsMipBackend.scip(),
                OrToolsMipBackend.highs(HIGHS_LIMIT_MILLIS),
                HighsDirectBackend(),
            ) + miniZinc?.let { executable -> MiniZincEngine.entries.map { MiniZincBackend(it, executable) } }.orEmpty()
        return backends
    }
}
