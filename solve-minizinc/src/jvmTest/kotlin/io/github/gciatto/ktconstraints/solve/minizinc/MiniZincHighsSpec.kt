package io.github.gciatto.ktconstraints.solve.minizinc

import io.github.gciatto.ktconstraints.test.solve.DifferentialCase
import io.github.gciatto.ktconstraints.test.solve.differentialContract
import io.github.gciatto.ktconstraints.test.solve.incrementalBackendContract
import io.github.gciatto.ktconstraints.test.solve.solverContract
import io.kotest.core.spec.style.FunSpec

/** Real highs contracts; complete enumeration is explicitly unsupported. */
class MiniZincHighsSpec :
    FunSpec({
        val executable = System.getenv("MINIZINC_EXECUTABLE")
        val engines = System.getenv("MINIZINC_ENGINES")?.split(',').orEmpty()
        if (executable == null || "highs" !in engines) {
            test("requires-explicitly-requested-highs-runtime").config(enabled = false) {}
        } else {
            include(solverContract(enumeration = false) { MiniZincBackend(MiniZincEngine.HIGHS, executable).createSolver() })
            include(
                incrementalBackendContract(floatingPoint = true, globals = true, affineOnly = false, quadratic = false) {
                    MiniZincBackend(MiniZincEngine.HIGHS, executable)
                },
            )
            include(
                differentialContract(
                    "highs/minizinc",
                    enumeration = false,
                    DifferentialCase.catalogue().filter { it.name != DifferentialCase.NONLINEAR_PRODUCTS },
                ) { MiniZincBackend(MiniZincEngine.HIGHS, executable).createSolver() },
            )
        }
    })
