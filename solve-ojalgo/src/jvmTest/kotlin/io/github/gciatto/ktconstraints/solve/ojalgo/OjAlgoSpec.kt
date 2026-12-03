package io.github.gciatto.ktconstraints.solve.ojalgo

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.core.integer.IntLiteral
import io.github.gciatto.ktconstraints.core.integer.IntVar
import io.github.gciatto.ktconstraints.core.integer.arithmetic.LinearSum
import io.github.gciatto.ktconstraints.core.integer.relation.IntEquality
import io.github.gciatto.ktconstraints.core.real.RealVar
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.NumericTolerance
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.linear.FloatingPointPrograms
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.solve.result.TerminationReason
import io.github.gciatto.ktconstraints.solve.spi.withSolver
import io.github.gciatto.ktconstraints.test.solve.DifferentialCase
import io.github.gciatto.ktconstraints.test.solve.differentialContract
import io.github.gciatto.ktconstraints.test.solve.incrementalBackendContract
import io.github.gciatto.ktconstraints.test.solve.linearProgrammingContract
import io.github.gciatto.ktconstraints.test.solve.quadraticProgrammingContract
import io.github.gciatto.ktconstraints.test.solve.solverContract
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withTests
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.gciatto.kt.math.BigInteger
import kotlin.random.Random

/** Shared execution and numerical contracts for the JVM ojAlgo route. */
class OjAlgoSpec :
    FunSpec({
        include(solverContract(enumeration = false, globals = false) { OjAlgoBackend().createSolver() })
        include(
            incrementalBackendContract(floatingPoint = true, globals = false, quadratic = true, mixedInteger = true) { OjAlgoBackend() },
        )
        include(linearProgrammingContract(NumericTolerance()) { OjAlgoBackend().createSolver() })
        include(quadraticProgrammingContract(NumericTolerance(), mixedInteger = true) { OjAlgoBackend().createSolver() })

        include(
            differentialContract(
                "ojalgo/direct",
                enumeration = false,
                DifferentialCase.catalogue().filter { OjAlgoBackend().support(ConstraintModel.of(it.build)).isSupported },
            ) { OjAlgoBackend().createSolver() },
        )

        withTests(nameFn = { "ojalgo/unused-column-retains-bounds/$it" }, listOf(5..8, -8..-5)) { bounds ->
            lateinit var x: IntVar
            val model = ConstraintModel.of { x = intVar("unused", bounds) }
            val result = OjAlgoBackend().withSolver { it.solve(model) }
            result.status shouldBe SolveStatus.FEASIBLE
            val value = checkNotNull(result.assignment?.valueOf(x))
            (value >= BigInteger.of(bounds.first.toLong()) && value <= BigInteger.of(bounds.last.toLong())) shouldBe true
        }

        test("ojalgo/java-can-create-and-close-a-solver") {
            OjAlgoJavaSmoke.descriptorId() shouldBe "ojalgo/direct"
        }

        test("ojalgo/nonconvex-objectives-are-rejected-by-support") {
            val model = ConstraintModel.of { minimize(realVar("x") * realVar("y")) }
            OjAlgoBackend().support(model, SolveOptions(numericTolerance = NumericTolerance())).unsupported shouldBe
                listOf(FloatingPointPrograms.NONCONVEX)
        }

        test("ojalgo/real-models-need-a-tolerance") {
            val model = ConstraintModel.of { maximize(realVar("r")) }
            OjAlgoBackend().support(model, SolveOptions()).unsupported shouldBe listOf(FloatingPointPrograms.TOLERANCE_NEEDED)
            OjAlgoBackend().support(model, SolveOptions(numericTolerance = NumericTolerance())).isSupported shouldBe true
        }

        test("ojalgo/hessian-diagonal-and-cross-term-scaling") {
            lateinit var x: RealVar
            lateinit var y: RealVar
            val model =
                ConstraintModel.of {
                    x = realVar("x")
                    y = realVar("y")
                    // Unique minimum (1, 2), with both a diagonal and an off-diagonal Hessian entry.
                    minimize((x + y - 3).square() + (x - 1).square())
                }
            val result = OjAlgoBackend().withSolver { it.solve(model, SolveOptions(numericTolerance = NumericTolerance())) }
            result.status shouldBe SolveStatus.OPTIMAL
            val assignment = checkNotNull(result.assignment)

            fun near(
                actual: Rational,
                expected: Long,
            ) = (actual - Rational.of(expected)).let {
                it >= Rational.of(-1, 1_000_000) && it <= Rational.of(1, 1_000_000)
            }
            near(checkNotNull(assignment.valueOf(x)), 1) shouldBe true
            near(checkNotNull(assignment.valueOf(y)), 2) shouldBe true
        }

        test("ojalgo/a-deadline-during-search-is-not-infeasibility") {
            val result = OjAlgoBackend().withSolver { it.solve(marketSplit(), SolveOptions(timeoutMillis = 1)) }
            result.status shouldBe SolveStatus.UNKNOWN
            result.terminationReason shouldBe TerminationReason.TIMEOUT
        }

        test("ojalgo/cancel-during-search-stops-the-worker") {
            OjAlgoBackend().withSolver { solver ->
                val stream = solver.solutions(marketSplit())
                withTimeout(10_000) {
                    coroutineScope {
                        val reading = async { stream.next() }
                        while (!ojAlgoWorkerRunning()) delay(1)
                        delay(50)
                        stream.terminalResult shouldBe null
                        stream.cancel()
                        stream.terminalResult?.terminationReason shouldBe TerminationReason.CANCELLED
                        reading.await()
                        while (ojAlgoWorkerRunning()) delay(1)
                    }
                }
            }
        }

        test("ojalgo/a-zero-budget-is-a-timeout") {
            val model = ConstraintModel.of { maximize(intVar("x", 0..3)) }
            val result = OjAlgoBackend().withSolver { it.solve(model, SolveOptions(timeoutMillis = 0)) }
            result.status shouldBe SolveStatus.UNKNOWN
            result.terminationReason shouldBe TerminationReason.TIMEOUT
        }
    })

/** Few equalities over binaries keep branch and bound busy long enough to interrupt. */
private fun marketSplit(): ConstraintModel {
    val random = Random(7)
    return ConstraintModel.of {
        val xs = (0 until 40).map { intVar("x$it", 0..1) }
        repeat(5) {
            val weights = xs.map { BigInteger.of(random.nextInt(100).toLong()) }
            val half = weights.fold(BigInteger.ZERO) { total, weight -> total + weight } / BigInteger.TWO
            add(IntEquality(LinearSum(xs, weights), IntLiteral(half)))
        }
    }
}

private fun ojAlgoWorkerRunning(): Boolean = Thread.getAllStackTraces().keys.any { it.name == "kt-constraints-ojalgo" && it.isAlive }
