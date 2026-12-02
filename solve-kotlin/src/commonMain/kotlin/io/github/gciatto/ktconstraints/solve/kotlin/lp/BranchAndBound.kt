package io.github.gciatto.ktconstraints.solve.kotlin.lp

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.solve.linear.LinearProgram
import org.gciatto.kt.math.BigInteger

/**
 * Exact branch and bound over the integer columns of a continuous [Relaxation]: a [LinearRelaxation] for LP/MILP, or
 * exact QP relaxations for convex MIQP. The search plunges: after a branching it dives into the child nearer the
 * relaxation's value, and once a dive ends it resumes from the open node with the best bound, so [bestBound] tightens
 * steadily. Columns are chosen by pseudocost, the objective lost per unit of past branchings, and every fractional
 * relaxation is also rounded, which often finds incumbents early. Nodes are pruned when their relaxation cannot beat
 * the incumbent. Relaxations report only certified results and interrupt with [SimplexStopped] otherwise, so an
 * [Outcome.Optimal] reached without stopping is a proof.
 */
internal class BranchAndBound(
    /** Continuous optimizer and exact point checks. */
    private val relaxation: Relaxation,
    /** Cooperative cancellation and resource-limit probe. */
    private val stopped: () -> Boolean = { false },
) {
    /** Preserves the LP entry point and its root-cut configuration. */
    constructor(program: LinearProgram, stopped: () -> Boolean = { false }, cutRounds: Int = 0) :
        this(LinearRelaxation(program, stopped, cutRounds), stopped)

    /** Integer columns supplied by the relaxation. */
    private val integers = relaxation.integers

    /** Learned branching losses by integer column. */
    private val pseudocosts = HashMap<Int, Pseudocost>()

    /** Unexplored nodes of the main search, and the node being explored: together they bound what is left. */
    private var frontier: List<Node> = emptyList()

    /** The latest root relaxation value: before any node is branched, it bounds every integral solution. */
    private var rootBound: DeltaRational? = null

    /** Node retained when a relaxation is interrupted. */
    private var current: Node? = null

    /** The best integral solution so far, readable after [SimplexStopped] interrupts [maximize]. */
    var incumbent: Incumbent? = null
        private set

    /**
     * After [SimplexStopped] interrupts [maximize]: an upper bound on the score of every integral solution, or null
     * when the root relaxation was not solved. Every unexplored node's bound is its parent's relaxation value.
     */
    fun bestBound(): DeltaRational? {
        val pending = frontier + listOfNotNull(current)
        val open =
            if (pending.isEmpty() ||
                pending.any { it.bound == null }
            ) {
                (rootBound ?: relaxation.initialBound)
            } else {
                pending.mapNotNull { it.bound }.max()
            }
        return open?.let { listOfNotNull(it, incumbent?.score).max() }
    }

    /** Visited nodes, including auxiliary feasibility searches. */
    private var nodes = 0L

    /** Completed worker counters, collected only after structured worker shutdown. */
    private var parallelStatistics: Map<String, String>? = null

    /** Requested search concurrency, including verified root shortcuts. */
    private var workers = 1

    /** Search counters, for result metadata. */
    fun statistics(): Map<String, String> =
        parallelStatistics ?: (mapOf("nodes" to nodes.toString(), "workers" to workers.toString()) + relaxation.statistics())

    /** Maximizes the relaxation's score over integral points. */
    fun maximize(score: Map<Int, Rational> = emptyMap()): Outcome {
        relaxation.prepare(score)?.let { proven ->
            incumbent = proven
            return Outcome.Optimal(proven)
        }
        return search(score, emptyList(), stopAtFirst = false)
    }

    /** Prepares once, then searches with isolated relaxations; one worker retains the original search exactly. */
    suspend fun maximizeParallel(
        workers: Int,
        factory: (() -> Boolean) -> Relaxation,
        score: Map<Int, Rational> = emptyMap(),
    ): Outcome {
        require(workers >= 1)
        if (workers == 1) return maximize(score)
        this.workers = workers
        relaxation.prepare(score)?.let { proven ->
            incumbent = proven
            return Outcome.Optimal(proven)
        }
        rootBound = relaxation.initialBound
        val search =
            ParallelSearch(
                workers,
                { probe -> factory(probe).also { relaxation.copyPreparationTo(it) } },
                stopped,
                score,
            ) { pending, best ->
                frontier = pending
                incumbent = best
            }
        return try {
            search.maximize()
        } finally {
            parallelStatistics = search.statistics(relaxation.statistics())
        }
    }

    /** Solves one worker-owned node, leaving global pruning and incumbent publication to the coordinator. */
    internal fun expand(
        node: Node,
        score: Map<Int, Rational>,
        best: Incumbent?,
    ): SearchExpansion {
        if (stopped()) throw SimplexStopped()
        if (best != null && node.bound?.let { it <= best.score } == true) return SearchExpansion()
        nodes++
        node.restoreWarmStart(relaxation)
        val result = relaxation.solve(score, node.tightenings, false)
        if (result == Relaxation.Result.Infeasible) return SearchExpansion()
        if (result == Relaxation.Result.Unbounded) {
            val feasible = search(emptyMap(), node.tightenings, stopAtFirst = true) != Outcome.Infeasible
            return SearchExpansion(unbounded = feasible)
        }
        val bound = (result as Relaxation.Result.Optimal).bound
        node.branch?.let { learn(it, requireNotNull(node.bound), bound) }
        if (best != null && bound <= best.score) return SearchExpansion()
        val branching = branching() ?: return SearchExpansion(incumbent = Incumbent(relaxation.values(), bound))
        return SearchExpansion(children(node, branching, bound, parallel = true), rounded(score, false))
    }

    /** Explores one tree, optionally stopping at the first integer-feasible point. */
    @Suppress("CyclomaticComplexMethod", "LongMethod") // One loop owns node selection, pruning and branching.
    private fun search(
        score: Map<Int, Rational>,
        root: List<Relaxation.Tightening>,
        stopAtFirst: Boolean,
    ): Outcome {
        val open = mutableListOf(Node(root, null, null))
        if (!stopAtFirst) frontier = open
        var plunge = true
        var best: Incumbent? = null

        /** Records an incumbent without disturbing the outer optimization during feasibility search. */
        fun improve(found: Incumbent) {
            best = found
            if (!stopAtFirst) incumbent = found
        }
        while (open.isNotEmpty()) {
            if (stopped()) throw SimplexStopped()
            // shortcut: best-bound selection scans the open list; upgrade to a heap if trees reach many thousands of nodes.
            val node = if (plunge) open.removeLast() else open.removeAt(open.indices.maxBy { requireNotNull(open[it].bound) })
            if (!stopAtFirst) current = node
            plunge = false
            val incumbentScore = best?.score
            if (incumbentScore != null && node.bound != null && node.bound <= incumbentScore) continue
            nodes++
            node.restoreWarmStart(relaxation)
            val result = relaxation.solve(score, node.tightenings, stopAtFirst)
            if (result == Relaxation.Result.Infeasible) continue
            if (result == Relaxation.Result.Unbounded) {
                // A rational recession ray preserves integrality after scaling, provided an integer point exists.
                if (stopAtFirst || search(emptyMap(), node.tightenings, stopAtFirst = true) != Outcome.Infeasible) return Outcome.Unbounded
                continue
            }
            val bound = (result as Relaxation.Result.Optimal).bound
            if (!stopAtFirst && node.tightenings.isEmpty()) rootBound = bound
            if (!stopAtFirst) node.branch?.let { learn(it, requireNotNull(node.bound), bound) }
            if (incumbentScore != null && bound <= incumbentScore) continue
            val branching = branching()
            if (branching == null) {
                val found = Incumbent(relaxation.values(), bound)
                improve(found)
                if (stopAtFirst) return Outcome.Optimal(found)
                continue
            }
            rounded(score, stopAtFirst)?.let { found ->
                if (best?.let { found.score > it.score } != false) improve(found)
                if (stopAtFirst) return Outcome.Optimal(found)
            }
            open.addAll(children(node, branching, bound))
            plunge = true
        }
        if (!stopAtFirst) current = null
        return best?.let { Outcome.Optimal(it) } ?: Outcome.Infeasible
    }

    /** The two children, with the nearer integer last so the search dives into it first. */
    private fun children(
        node: Node,
        index: Int,
        bound: DeltaRational,
        parallel: Boolean = false,
    ): List<Node> {
        val restoreWarmStart =
            if (parallel) {
                relaxation.saveWorkerWarmStart()
            } else {
                relaxation.saveWarmStart().let { restore -> { _: Relaxation -> restore() } }
            }
        val floor = relaxation.floor(index)
        val fraction = relaxation.value(index) - Rational.of(floor)
        val down =
            Node(
                node.tightenings + Relaxation.Tightening(index, null, Rational.of(floor)),
                bound,
                Branch(index, false, fraction),
                restoreWarmStart,
            )
        val up =
            Node(
                node.tightenings + Relaxation.Tightening(index, Rational.of(floor + BigInteger.ONE), null),
                bound,
                Branch(index, true, Rational.ONE - fraction),
                restoreWarmStart,
            )
        return if (fraction >= HALF) listOf(down, up) else listOf(up, down)
    }

    /** Records how much a branching on [branch]'s column cost, per unit it moved the column. */
    private fun learn(
        branch: Branch,
        parent: DeltaRational,
        bound: DeltaRational,
    ) {
        if (branch.distance == Rational.ZERO) return
        val loss = (parent.real - bound.real).let { if (it < Rational.ZERO) Rational.ZERO else it }
        pseudocosts.getOrPut(branch.index) { Pseudocost() }.record(branch.up, loss / branch.distance)
    }

    /**
     * The fractional integer column whose branching is expected to lose the most on both sides (the product of the
     * pseudocost estimates, unknown ones taken as 1), lowest index first; null when all are integral.
     */
    private fun branching(): Int? {
        var chosen: Int? = null
        var best = Rational.ZERO
        for (index in integers) {
            if (relaxation.integral(index)) continue
            val fraction = relaxation.value(index) - Rational.of(relaxation.floor(index))
            val costs = pseudocosts[index]
            val down = maxOf((costs?.estimate(false) ?: Rational.ONE) * fraction, MINIMUM_GAIN)
            val up = maxOf((costs?.estimate(true) ?: Rational.ONE) * (Rational.ONE - fraction), MINIMUM_GAIN)
            val gain = down * up
            if (chosen == null || gain > best) {
                chosen = index
                best = gain
            }
        }
        return chosen
    }

    /** The relaxation with every integer column rounded to its nearest integer, when that is a solution. */
    private fun rounded(
        score: Map<Int, Rational>,
        feasibility: Boolean,
    ): Incumbent? {
        val values = relaxation.values().toMutableList()
        integers.forEach { values[it] = Rational.of((values[it] + HALF).floor()) }
        val scoreAtPoint = relaxation.candidate(values, score, feasibility) ?: return null
        return Incumbent(values, scoreAtPoint)
    }

    /** Pending work: bounds on top of the program's, the parent's relaxation value, and the branching that made it. */
    internal class Node(
        /** Inherited integer-column bounds. */
        val tightenings: List<Relaxation.Tightening>,
        /** Parent relaxation bound. */
        val bound: DeltaRational?,
        /** Branch responsible for this node. */
        val branch: Branch?,
        /** Restores the parent hint, retained only while this node remains pending. */
        val restoreWarmStart: (Relaxation) -> Unit = {},
    )

    /** A branching on column [index], [up] or down, moving it by [distance] from the parent's value. */
    internal class Branch(
        /** Integer column index. */
        val index: Int,
        /** Whether the lower bound was raised. */
        val up: Boolean,
        /** Distance from the parent value to the new bound. */
        val distance: Rational,
    )

    /** Average objective loss per unit of branching on one column, per direction. */
    private class Pseudocost {
        /** Accumulated loss, down then up. */
        private val total = arrayOf(Rational.ZERO, Rational.ZERO)

        /** Observations per direction. */
        private val count = intArrayOf(0, 0)

        /** Adds an observed loss per unit moved. */
        fun record(
            up: Boolean,
            loss: Rational,
        ) {
            val side = if (up) 1 else 0
            total[side] += loss
            count[side]++
        }

        /** Average observed loss, or null before the first observation. */
        fun estimate(up: Boolean): Rational? {
            val side = if (up) 1 else 0
            return if (count[side] == 0) null else total[side] / Rational.of(count[side].toLong())
        }
    }

    /** An integral solution: exact values per column, and the score of the relaxation it came from. */
    class Incumbent(
        /** Exact column values of the integral point. */
        val values: List<Rational>,
        /** Exact maximization score. */
        val score: DeltaRational,
    )

    /** How a search ended. */
    sealed interface Outcome {
        /** No integral point satisfies the program. */
        data object Infeasible : Outcome

        /** Integral points exist and the objective improves without limit. */
        data object Unbounded : Outcome

        /** The best integral point, proven optimal by a complete search. */
        data class Optimal(
            /** Proven best integral point. */
            val incumbent: Incumbent,
        ) : Outcome
    }

    /** Exact branching policy constants. */
    private companion object {
        /** Nearest-integer rounding threshold. */
        val HALF: Rational = Rational.of(1, 2)

        /** Positive floor for the pseudocost product. */
        val MINIMUM_GAIN: Rational = Rational.of(1, 1_000_000)
    }
}
