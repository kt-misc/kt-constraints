package io.github.gciatto.ktconstraints.solve.highs

import com.sun.jna.Platform
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.NumericTolerance
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.linear.FloatingPointPrograms
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.solve.result.TerminationReason
import io.github.gciatto.ktconstraints.solve.spi.withSolver
import io.github.gciatto.ktconstraints.test.solve.continuousQpInterruptionModel
import io.github.gciatto.ktconstraints.test.solve.incrementalBackendContract
import io.github.gciatto.ktconstraints.test.solve.interruptionContract
import io.github.gciatto.ktconstraints.test.solve.linearProgrammingContract
import io.github.gciatto.ktconstraints.test.solve.quadraticProgrammingContract
import io.github.gciatto.ktconstraints.test.solve.solverContract
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** JVM C API contracts against the bundled HiGHS, or the library selected by `KT_CONSTRAINTS_HIGHS_LIBRARY`. */
class HighsDirectSpec :
    FunSpec({
        test("highs-direct/library-loading-failures-are-availability-reasons") {
            val backend = HighsDirectBackend("/nonexistent/kt-constraints/libhighs.so")
            backend.availability().available shouldBe false
            backend.availability().reason.isNullOrBlank() shouldBe false
        }

        test("highs-direct/one-library-per-process").config(enabled = !Platform.isMac()) {
            HighsDirectBackend().availability().available shouldBe true
            HighsDirectBackend("/another/libhighs.so")
                .availability()
                .reason
                .orEmpty()
                .contains("one library per process") shouldBe true
        }

        // macOS merges C++ weak symbols across libraries, so a second HiGHS would run parts of OR-Tools' own.
        test("highs-direct/macos-uses-only-the-highs-of-or-tools").config(enabled = Platform.isMac()) {
            HighsDirectBackend().availability().available shouldBe true
            HighsDirectBackend("/another/libhighs.dylib")
                .availability()
                .reason
                .orEmpty()
                .contains("beside OR-Tools") shouldBe true
        }

        test("highs-direct/real-models-need-a-tolerance") {
            val model = ConstraintModel.of { maximize(realVar("r")) }
            val backend = HighsDirectBackend("/nonexistent/kt-constraints/libhighs.so")
            backend.support(model, SolveOptions()).unsupported shouldBe listOf(FloatingPointPrograms.TOLERANCE_NEEDED)
            backend.support(model, SolveOptions(numericTolerance = NumericTolerance())).isSupported shouldBe true
        }

        include(solverContract(enumeration = false, globals = false) { HighsDirectBackend().createSolver() })
        include(incrementalBackendContract(floatingPoint = true, globals = false, quadratic = true) { HighsDirectBackend() })
        include(linearProgrammingContract(NumericTolerance()) { HighsDirectBackend().createSolver() })
        include(quadraticProgrammingContract(NumericTolerance(), mixedInteger = false) { HighsDirectBackend().createSolver() })

        JvmHighsLibrary.load(JvmHighsLibrary.defaultPath) shouldBe null
        val version = JvmHighsLibrary.version()
        val (major, minor) = version.split('.').map { it.toIntOrNull() ?: 0 } + listOf(0, 0)
        val unsupported = "HiGHS $version has no QP interrupt callback".takeIf { major == 1 && minor < 16 }
        include(
            interruptionContract(
                cancellationUnsupported = unsupported,
                family = "qp",
                options = SolveOptions(numericTolerance = NumericTolerance()),
                model = { continuousQpInterruptionModel() },
                closureUnsupported = unsupported,
            ) { HighsDirectBackend().createSolver() },
        )

        test("highs-direct/a-zero-budget-is-a-timeout") {
            val model = ConstraintModel.of { maximize(intVar("x", 0..3)) }
            val result = HighsDirectBackend().withSolver { it.solve(model, SolveOptions(timeoutMillis = 0)) }
            result.status shouldBe SolveStatus.UNKNOWN
            result.terminationReason shouldBe TerminationReason.TIMEOUT
        }
    })
