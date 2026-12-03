package io.github.gciatto.ktconstraints.solve.minizinc

import io.github.gciatto.ktconstraints.test.solve.DifferentialCase
import io.github.gciatto.ktconstraints.test.solve.differentialContract
import io.github.gciatto.ktconstraints.test.solve.incrementalBackendContract
import io.github.gciatto.ktconstraints.test.solve.solverContract
import io.kotest.core.spec.style.FunSpec

/** Real cbc contracts; complete enumeration is explicitly unsupported. */
class MiniZincCbcSpec :
    FunSpec({
        val executable = System.getenv("MINIZINC_EXECUTABLE")
        val engines = System.getenv("MINIZINC_ENGINES")?.split(',').orEmpty()
        if (executable == null || "cbc" !in engines) {
            test("requires-explicitly-requested-cbc-runtime").config(enabled = false) {}
        } else {
            include(solverContract(enumeration = false) { MiniZincBackend(MiniZincEngine.CBC, executable).createSolver() })
            include(
                incrementalBackendContract(floatingPoint = true, globals = true, affineOnly = false, quadratic = false) {
                    MiniZincBackend(MiniZincEngine.CBC, executable)
                },
            )
            include(
                differentialContract(
                    "cbc/minizinc",
                    enumeration = false,
                    DifferentialCase.catalogue().filter { it.name != DifferentialCase.NONLINEAR_PRODUCTS },
                ) { MiniZincBackend(MiniZincEngine.CBC, executable).createSolver() },
            )
        }
    })
