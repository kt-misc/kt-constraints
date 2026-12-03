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
import kotlin.random.Random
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

/** A small dense market split; hard search without costly benchmark optimum enumeration or model construction. */
internal fun interruptionModel(family: String = "integer"): ConstraintModel {
    val random = Random(7)
    return ConstraintModel.of {
        val xs = List(48) { intVar("split$it", 0..1) }
        repeat(5) {
            val weights = xs.map { BigInteger.of(random.nextInt(100)) }
            val half = weights.fold(BigInteger.ZERO) { sum, weight -> sum + weight } / BigInteger.TWO
            add(IntEquality(LinearSum(xs, weights), IntLiteral(half)))
        }
        if (family != "integer") {
            val r = realVar("r")
            add(r ge 0)
            add(r le 1)
            if (family == "miqp") minimize(r.square() + IntToReal(xs.first()).square()) else minimize(r)
        }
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
