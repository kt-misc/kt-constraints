package io.github.gciatto.ktconstraints.solve.kotlin.lp

import io.github.gciatto.ktconstraints.core.Rational
import org.gciatto.kt.math.BigInteger

/** Continuous node optimization and exact candidate checking for the shared integer search. */
internal interface Relaxation {
    /** Columns whose integrality the search must enforce. */
    val integers: List<Int>

    /** Root bound established during optional preparation. */
    val initialBound: DeltaRational? get() = null

    /** Optional verified shortcut and root strengthening before visiting nodes. */
    suspend fun prepare(score: Map<Int, Rational>): BranchAndBound.Incumbent? = null

    /** Captures a hint restored on this relaxation before solving either child sequentially. */
    fun saveWarmStart(): () -> Unit = {}

    /** Captures an immutable hint that can be restored on an isolated receiving worker. */
    fun saveWorkerWarmStart(): (Relaxation) -> Unit = {}

    /** Transfers immutable root strengthening to an isolated worker before it starts. */
    fun copyPreparationTo(worker: Relaxation) = Unit

    /**
     * Solves a node; feasibility searches ignore the optimization objective. Scores use maximization convention:
     * [LinearRelaxation] evaluates the supplied linear [score] without the objective constant; `QuadraticRelaxation`
     * evaluates its stored objective including its constant. [candidate] and every bound use the same convention.
     */
    suspend fun solve(
        score: Map<Int, Rational>,
        bounds: List<Tightening>,
        feasibility: Boolean,
    ): Result

    /** Exact concrete values of the last optimal relaxation. */
    fun values(): List<Rational>

    /** Real part of a column, for pseudocost distances. */
    fun value(index: Int): Rational

    /** Greatest integer below the symbolic column value. */
    fun floor(index: Int): BigInteger

    /** Whether the symbolic column value is an attained integer. */
    fun integral(index: Int): Boolean

    /**
     * Exact candidate score in [solve]'s convention, or null if the point violates the original program.
     * Linear scores omit the objective constant; quadratic scores include it. Feasibility searches supply an empty
     * linear score, and quadratic relaxations return zero in feasibility mode.
     */
    fun candidate(
        values: List<Rational>,
        score: Map<Int, Rational>,
        feasibility: Boolean,
    ): DeltaRational?

    /** Relaxation work counters; search owns the node counter. */
    fun statistics(): Map<String, String>

    /** Bounds added to an integer column; null retains its inherited bound. */
    class Tightening(
        /** Column to tighten. */
        val index: Int,
        /** Inclusive lower bound. */
        val lower: Rational?,
        /** Inclusive upper bound. */
        val upper: Rational?,
    )

    /** Certified mathematical result of a continuous relaxation. */
    sealed interface Result {
        /** The node has no feasible real point. */
        data object Infeasible : Result

        /** A checked improving recession ray exists. */
        data object Unbounded : Result

        /** The exact upper bound in maximization convention. */
        data class Optimal(
            /** Certified relaxation bound. */
            val bound: DeltaRational,
        ) : Result
    }
}
