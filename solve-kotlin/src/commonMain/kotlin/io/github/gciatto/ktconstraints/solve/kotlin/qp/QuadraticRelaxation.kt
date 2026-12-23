package io.github.gciatto.ktconstraints.solve.kotlin.qp

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.solve.kotlin.lp.DeltaRational
import io.github.gciatto.ktconstraints.solve.kotlin.lp.LinearRelaxation
import io.github.gciatto.ktconstraints.solve.kotlin.lp.Relaxation
import io.github.gciatto.ktconstraints.solve.kotlin.lp.SimplexStopped
import io.github.gciatto.ktconstraints.solve.linear.LinearSolution
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram
import org.gciatto.kt.math.BigInteger

/**
 * Exact convex QP relaxations of a mixed-integer quadratic program, in the search's maximization convention. Node
 * optima are KKT-checked by [VerifiedQpSolver]; an unknown node interrupts the search with [SimplexStopped].
 */
internal class QuadraticRelaxation(
    /** Original mixed-integer objective and rows. */
    private val program: QuadraticProgram,
    /** Cooperative cancellation and timeout probe. */
    private val stopped: () -> Boolean = { false },
    /** Per-node active-set limit; exhaustion interrupts the integer proof. */
    private val iterationBudget: Int = 10_000,
    /** Allows differential checks against cold node solves. */
    private val warmStarts: Boolean = true,
) : Relaxation {
    /** LP feasibility ignores the quadratic objective when testing the recession-ray argument. */
    private val feasibility = LinearRelaxation(program.linear, stopped)

    /** Original objective sign converted to the search's maximization convention. */
    private val sign = if (program.objective?.maximize == true) Rational.ONE else Rational.of(-1)

    /** Last node's continuous point. */
    private var point = emptyList<Rational>()

    /** Parent hint restored by the search before a child is solved. */
    private var start: QpWarmStart? = null

    /** Exact active-set iterations across all nodes. */
    private var iterations = 0

    /** Columns whose integrality is enforced by the shared search. */
    override val integers = program.columns.indices.filter { program.columns[it].integer }

    /** Solves tightened continuous nodes; unknown evidence interrupts the entire proof. */
    override suspend fun solve(
        score: Map<Int, Rational>,
        bounds: List<Relaxation.Tightening>,
        feasibility: Boolean,
    ): Relaxation.Result {
        if (stopped()) throw SimplexStopped()
        if (feasibility) {
            val result = this.feasibility.solve(emptyMap(), bounds, true)
            if (result is Relaxation.Result.Optimal) point = this.feasibility.values()
            return result
        }
        val lower = mutableMapOf<Int, Rational>()
        val upper = mutableMapOf<Int, Rational>()
        for (bound in bounds) {
            bound.lower?.let { lower[bound.index] = maxOf(lower[bound.index] ?: it, it) }
            bound.upper?.let { upper[bound.index] = minOf(upper[bound.index] ?: it, it) }
        }
        val overrides =
            integers.associateWith { j ->
                val column = program.columns[j]
                val lo = listOfNotNull(column.lower, lower[j]).maxOrNull()
                val hi = listOfNotNull(column.upper, upper[j]).minOrNull()
                lo to hi
            }
        val problem = QuadraticProblem(program, overrides, relaxIntegers = true)
        val solver = VerifiedQpSolver(program, problem, stopped)
        val hint = start.takeIf { warmStarts && bounds.isNotEmpty() }
        val result = solver.solve(iterationBudget, hint)
        iterations += solver.iterations
        return when (result) {
            is QpResult.Optimal -> {
                point = result.x
                if (warmStarts) start = solver.warmStart
                Relaxation.Result.Optimal(DeltaRational.of(result.objective * sign))
            }
            is QpResult.Infeasible -> Relaxation.Result.Infeasible
            is QpResult.Unbounded -> Relaxation.Result.Unbounded
            QpResult.Unknown -> throw SimplexStopped()
        }
    }

    /** Both children retain their parent's final working set even if other nodes are solved first. */
    override fun saveWarmStart(): () -> Unit {
        val parent = start
        return { start = parent }
    }

    /** Transfers only immutable hint data; the action never mutates the sending relaxation. */
    override fun saveWorkerWarmStart(): (Relaxation) -> Unit {
        val parent = start
        return { (it as QuadraticRelaxation).start = parent }
    }

    /** Concrete point from the most recent certified optimum. */
    override fun values(): List<Rational> = point

    /** Exact column value at the last optimum. */
    override fun value(index: Int): Rational = point[index]

    /** Greatest integer no larger than the current exact column value. */
    override fun floor(index: Int): BigInteger = point[index].floor()

    /** Whether the current column is an exact integer. */
    override fun integral(index: Int): Boolean = point[index].isInteger

    /** Checks the rounded mixed-integer point and evaluates its quadratic objective exactly. */
    override fun candidate(
        values: List<Rational>,
        score: Map<Int, Rational>,
        feasibility: Boolean,
    ): DeltaRational? {
        if (!LinearSolution(program.linear, values).isFeasible) return null
        val objective = if (feasibility) Rational.ZERO else (program.objective?.evaluate(values) ?: Rational.ZERO) * sign
        return DeltaRational.of(objective)
    }

    /** Exact active-set iterations and auxiliary integer-feasibility LP work. */
    override fun statistics(): Map<String, String> = feasibility.statistics() + mapOf("qpIterations" to iterations.toString())
}
