package io.github.gciatto.ktconstraints.test.solve

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.core.integer.IntLiteral
import io.github.gciatto.ktconstraints.core.integer.IntToReal
import io.github.gciatto.ktconstraints.core.integer.arithmetic.LinearSum
import io.github.gciatto.ktconstraints.core.integer.relation.IntEquality
import io.github.gciatto.ktconstraints.core.real.RealExpr
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.ConstraintSolver
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.solve.result.TerminationReason
import io.github.gciatto.ktconstraints.solve.stream.forEachSolution
import io.kotest.core.spec.style.funSpec
import io.kotest.matchers.longs.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import org.gciatto.kt.math.BigInteger
import kotlin.time.TimeSource

/**
 * Running-search lifecycle checks, shared by every route. [cancellationUnsupported] names the upstream limitation
 * when an engine cannot stop its CPU work on cancellation, and [closureUnsupported] when it cannot on solver closure; [family], [model] and [options] select a capability-specific workload; that route must still meet the running timeout contract.
 */
fun interruptionContract(
    cancellationUnsupported: String? = null,
    family: String = "integer",
    options: SolveOptions = SolveOptions.DEFAULT,
    model: () -> ConstraintModel = { interruptionModel() },
    closureUnsupported: String? = null,
    create: () -> ConstraintSolver,
) = funSpec {
    test("interruption/$family/workload-runs-for-five-seconds") {
        val model = model()
        create().use { solver ->
            val result = solver.solve(model, options.copy(timeoutMillis = 5_000))
            result.terminationReason shouldBe TerminationReason.TIMEOUT
            (result.status in setOf(SolveStatus.UNKNOWN, SolveStatus.FEASIBLE)) shouldBe true
        }
    }

    test("interruption/$family/running-timeout-keeps-only-established-evidence") {
        val model = model()
        create().use { solver ->
            val started = TimeSource.Monotonic.markNow()
            val result = solver.solve(model, options.copy(timeoutMillis = 300))
            started.elapsedNow().inWholeMilliseconds shouldBeLessThanOrEqual 3_000L
            result.terminationReason shouldBe TerminationReason.TIMEOUT
            (result.status in setOf(SolveStatus.UNKNOWN, SolveStatus.FEASIBLE)) shouldBe true
        }
    }

    test("interruption/$family/cancel-running-solve${cancellationUnsupported?.let { "/unsupported: $it" }.orEmpty()}")
        .config(enabled = cancellationUnsupported == null) {
            val model = model()
            create().use { solver ->
                coroutineScope {
                    val solving = async { solver.solve(model, options.copy(timeoutMillis = 10_000)) }
                    delay(200)
                    solving.isCompleted shouldBe false
                    val started = TimeSource.Monotonic.markNow()
                    solving.cancel()
                    solving.join()
                    solver.close()
                    awaitSolverWorkers(solver.descriptor.engine)
                    started.elapsedNow().inWholeMilliseconds shouldBeLessThanOrEqual 3_000L
                }
            }
            create().use { it.solve(ConstraintModel.empty()).status shouldBe SolveStatus.FEASIBLE }
        }

    test("interruption/$family/close-solver-stops-running-stream${closureUnsupported?.let { "/unsupported: $it" }.orEmpty()}")
        .config(enabled = closureUnsupported == null) {
            val model = model()
            create().use { solver ->
                solver.solutions(model, options.copy(timeoutMillis = 10_000)).use { stream ->
                    coroutineScope {
                        val reading = async { stream.forEachSolution {} }
                        delay(200)
                        reading.isCompleted shouldBe false
                        val started = TimeSource.Monotonic.markNow()
                        solver.close()
                        val result = reading.await()
                        started.elapsedNow().inWholeMilliseconds shouldBeLessThanOrEqual 3_000L
                        result.terminationReason shouldBe TerminationReason.CANCELLED
                        (result.status in setOf(SolveStatus.UNKNOWN, SolveStatus.FEASIBLE)) shouldBe true
                    }
                }
            }
        }
}

/**
 * A market split (Cornuéjols and Dawande) with no 0/1 solution: five equations over 40 binaries, weights in 0..99 and
 * right-hand sides of half each weight sum. A meet-in-the-middle enumeration of all 2^20 subset sums of each half
 * proved it infeasible, so no route can end a running search by finding an answer: it must refute the instance,
 * which branching, cutting-plane, CP and clause-learning searches all take far longer than any budget here to do.
 */
private val INFEASIBLE_MARKET_SPLIT =
    listOf(
        intArrayOf(47, 14, 86, 40, 86, 32, 12, 40, 1, 48, 9, 27, 42, 62, 77, 52, 45, 59, 58, 75,
            6, 19, 47, 86, 61, 64, 99, 63, 89, 89, 89, 91, 7, 76, 31, 16, 3, 39, 55, 63),
        intArrayOf(51, 82, 42, 64, 75, 45, 45, 90, 75, 11, 72, 72, 51, 45, 91, 87, 64, 80, 50, 5,
            68, 55, 8, 84, 27, 25, 28, 84, 15, 79, 2, 95, 66, 88, 6, 14, 69, 50, 42, 76),
        intArrayOf(75, 94, 27, 54, 83, 78, 97, 20, 6, 98, 29, 16, 29, 77, 42, 45, 77, 26, 67, 14,
            75, 80, 21, 87, 91, 71, 47, 80, 4, 42, 48, 82, 26, 21, 77, 37, 74, 0, 60, 38),
        intArrayOf(95, 24, 82, 8, 53, 12, 13, 50, 28, 74, 54, 32, 11, 36, 3, 36, 85, 34, 51, 54,
            78, 35, 85, 31, 0, 41, 21, 97, 48, 57, 67, 46, 24, 87, 82, 75, 17, 63, 10, 2),
        intArrayOf(3, 31, 25, 2, 81, 30, 38, 26, 49, 96, 92, 96, 42, 61, 71, 6, 21, 83, 98, 81,
            87, 19, 66, 47, 83, 83, 69, 96, 34, 58, 45, 88, 67, 83, 46, 31, 56, 26, 36, 72),
    )
private val INFEASIBLE_MARKET_SPLIT_RHS = intArrayOf(1002, 1089, 1057, 900, 1112)

internal fun interruptionModel(family: String = "integer"): ConstraintModel =
    ConstraintModel.of {
        val xs = List(INFEASIBLE_MARKET_SPLIT.first().size) { intVar("split$it", 0..1) }
        INFEASIBLE_MARKET_SPLIT.forEachIndexed { row, weights ->
            add(IntEquality(LinearSum(xs, weights.map { BigInteger.of(it) }), IntLiteral(INFEASIBLE_MARKET_SPLIT_RHS[row])))
        }
        if (family != "integer") {
            val r = realVar("r")
            add(r ge 0)
            add(r le 1)
            if (family == "miqp") minimize(r.square() + IntToReal(xs.first()).square()) else minimize(r)
        }
    }

/**
 * A continuous convex QP over [columns] box-bounded reals with one budget equality and a diagonal Hessian; with the
 * default size, HiGHS 1.16's QP solver needs well over five seconds for it.
 */
fun continuousQpInterruptionModel(columns: Int = 2_500): ConstraintModel =
    ConstraintModel.of {
        val xs = List(columns) { realVar("q$it") }
        xs.forEach {
            add(it ge 0)
            add(it le 1)
        }
        add(balancedSum(xs) eq Rational.of(columns.toLong(), 2L))
        minimize(balancedSum(xs.mapIndexed { j, x -> x.square() - x * Rational.of(17L + j % 17, 17L) }))
    }

/** Keeps expression depth logarithmic, so translating thousands of terms cannot exhaust a native stack. */
private fun balancedSum(terms: List<RealExpr>): RealExpr =
    terms.singleOrNull() ?: (balancedSum(terms.subList(0, terms.size / 2)) + balancedSum(terms.subList(terms.size / 2, terms.size)))
