package io.github.gciatto.ktconstraints.solve.minizinc

import io.github.gciatto.ktconstraints.test.solve.differentialContract
import io.github.gciatto.ktconstraints.test.solve.incrementalBackendContract
import io.github.gciatto.ktconstraints.test.solve.solverContract
import io.kotest.core.spec.style.FunSpec

/** Real cp-sat conformance, enabled explicitly by the runtime test configuration. */
class MiniZincCpSatSpec :
    FunSpec({
        val executable = System.getenv("MINIZINC_EXECUTABLE")
        val engines = System.getenv("MINIZINC_ENGINES")?.split(',').orEmpty()
        if (executable == null || "cp-sat" !in engines) {
            test("requires-explicitly-requested-cp-sat-runtime").config(enabled = false) {}
        } else {
            include(solverContract { MiniZincBackend(MiniZincEngine.CP_SAT, executable).createSolver() })
            include(
                incrementalBackendContract(floatingPoint = false, globals = true, quadratic = false) {
                    MiniZincBackend(MiniZincEngine.CP_SAT, executable)
                },
            )
            include(differentialContract("cp-sat/minizinc") { MiniZincBackend(MiniZincEngine.CP_SAT, executable).createSolver() })
        }
    })
