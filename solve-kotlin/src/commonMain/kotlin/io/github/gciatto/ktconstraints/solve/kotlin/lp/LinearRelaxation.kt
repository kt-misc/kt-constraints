package io.github.gciatto.ktconstraints.solve.kotlin.lp

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.solve.linear.LinearProgram
import io.github.gciatto.ktconstraints.solve.linear.LinearRow
import io.github.gciatto.ktconstraints.solve.linear.LinearSolution
import io.github.gciatto.ktconstraints.solve.linear.approximate
import org.gciatto.kt.math.BigInteger

/** Reusable exact simplex, floating start, root cuts and LP certificate checks for integer search. */
internal class LinearRelaxation(
    /** Original linear program used for independent evidence checks. */
    private val program: LinearProgram,
    /** Cooperative interruption probe shared with the search. */
    private val stopped: () -> Boolean = { false },
    /**
     * Rounds of Gomory cuts at the root. Off by default: on the five mixed-integer benchmark families, every round slowed the
     * search overall (zero rounds took 610 ms, one 700 ms, five 14 s), as exact cut rows make every later pivot dearer.
     */
    private val cutRounds: Int = 0,
) : Relaxation {
    /** One simplex keeps its basis across all nodes. */
    private val simplex = Simplex(program, stopped = stopped)

    /** Globally valid root cuts, retained at every node. */
    private val cuts = mutableListOf<LinearRow>()

    /** Integer columns of the original program. */
    override val integers = program.columns.indices.filter { program.columns[it].integer }

    /** Latest root bound established while generating cuts. */
    override var initialBound: DeltaRational? = null
        private set

    /** Checks a floating basis exactly, then optionally strengthens the root. */
    override suspend fun prepare(score: Map<Int, Rational>): BranchAndBound.Incumbent? {
        val guess = FloatingSimplex(program, stopped).optimalBasis(score.mapValues { approximate(it.value) })
        if (guess != null) {
            VerifiedStart.optimum(program, score, guess, stopped)?.let { proven ->
                return proven
            }
            simplex.warmStart(guess)
        }
        if (integers.isNotEmpty()) cut(score)
        return null
    }

    /** Every worker must enforce the same globally valid cuts prepared before search. */
    override fun copyPreparationTo(worker: Relaxation) {
        require(worker is LinearRelaxation)
        worker.cuts.addAll(cuts)
        worker.simplex.addRows(cuts)
        worker.initialBound = initialBound
    }

    /** Simplex pivots and globally retained cut count. */
    override fun statistics(): Map<String, String> = mapOf("pivots" to simplex.pivots.toString(), "cuts" to cuts.size.toString())

    /** Repairs the shared basis at a node and checks standalone LP evidence. */
    override suspend fun solve(
        score: Map<Int, Rational>,
        bounds: List<Relaxation.Tightening>,
        feasibility: Boolean,
    ): Relaxation.Result {
        apply(bounds)
        if (!simplex.check()) {
            if (bounds.isEmpty() && cuts.isEmpty()) {
                certify(Certificates.refutes(simplex.conflict.map { Certificates.fact(program, it) }), "Farkas")
            }
            return Relaxation.Result.Infeasible
        }
        if (!simplex.maximize(score)) {
            certify(Certificates.isRay(program, simplex.ray, score), "ray")
            return Relaxation.Result.Unbounded
        }
        val bound = simplex.objectiveValue(score)
        if (bounds.isEmpty() && integers.isEmpty()) {
            certify(Certificates.bounds(simplex.duals.map { Certificates.fact(program, it) }, score, bound.real), "dual")
        }
        return Relaxation.Result.Optimal(bound)
    }

    /** Real part of the current symbolic value. */
    override fun value(index: Int): Rational = simplex.valueOf(index).real

    /** Floors strict endpoints correctly: an integer minus delta floors one lower. */
    override fun floor(index: Int): BigInteger {
        val value = simplex.valueOf(index)
        val floor = value.real.floor()
        return if (value.real.isInteger && value.delta < Rational.ZERO) floor - BigInteger.ONE else floor
    }

    /** Requires an integer real part with no infinitesimal component. */
    override fun integral(index: Int): Boolean = simplex.valueOf(index).let { it.delta == Rational.ZERO && it.real.isInteger }

    /** Checks the rounded point and evaluates its exact linear score. */
    override fun candidate(
        values: List<Rational>,
        score: Map<Int, Rational>,
        feasibility: Boolean,
    ): DeltaRational? {
        if (!LinearSolution(program, values).isFeasible) return null
        return DeltaRational.of(score.entries.fold(Rational.ZERO) { sum, (j, c) -> sum + c * values[j] })
    }

    /**
     * Tightens the root relaxation with rounds of Gomory cuts while they keep lowering its value; the search then
     * starts over on the tighter relaxation. shortcut: cuts are only generated at the root and never removed from the
     * pool; upgrade to local cuts and pool aging when benchmarks show large trees or bloated tableaux.
     */
    private suspend fun cut(score: Map<Int, Rational>) {
        var previous: DeltaRational? = null
        repeat(cutRounds) {
            apply(emptyList())
            if (!simplex.check() || !simplex.maximize(score)) return
            val value = simplex.objectiveValue(score)
            initialBound = value
            if (previous?.let { value >= it } == true) return
            previous = value
            val round = GomoryCuts.of(simplex, program, CUTS_PER_ROUND)
            if (round.isEmpty()) return
            cuts += round
            simplex.addRows(round)
        }
    }

    /**
     * Root evidence is checked against [program] itself: a refutation, a ray (valid at any node, since nodes only add
     * bounds) and, for pure linear programs, the dual bound. shortcut: deeper nodes' proofs are not checked, since
     * that would need a tree certificate; extend verification when tree certificates are implemented.
     */
    private fun certify(
        valid: Boolean,
        kind: String,
    ) = check(valid) { "The simplex produced an invalid $kind certificate" }

    /** Resets every integer column to its program bounds, then applies [node]'s tightenings. */
    private fun apply(node: List<Relaxation.Tightening>) {
        val lower = integers.associateWith { program.columns[it].lower?.let { b -> DeltaRational.of(b) } }.toMutableMap()
        val upper = integers.associateWith { program.columns[it].upper?.let { b -> DeltaRational.of(b) } }.toMutableMap()
        for (tightening in node) {
            tightening.lower?.let { new ->
                lower[tightening.index] =
                    lower[tightening.index]?.let { maxOf(it, DeltaRational.of(new)) } ?: DeltaRational.of(new)
            }
            tightening.upper?.let { new ->
                upper[tightening.index] =
                    upper[tightening.index]?.let { minOf(it, DeltaRational.of(new)) } ?: DeltaRational.of(new)
            }
        }
        integers.forEach { simplex.bound(it, lower[it], upper[it]) }
    }

    /** Substitutes a feasible positive epsilon for strict inequalities. */
    override fun values(): List<Rational> {
        val epsilon = simplex.epsilon()
        return List(program.columns.size) { simplex.valueOf(it).at(epsilon) }
    }

    /** Root-cut policy constants. */
    private companion object {
        /** Maximum new cuts per root round. */
        const val CUTS_PER_ROUND = 8
    }
}
