package io.github.gciatto.ktconstraints.solve.kotlin.lp

import io.github.gciatto.ktconstraints.core.Rational
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Confines the pool, incumbent and in-flight bounds to the calling coroutine. Workers exchange immutable node
 * evidence through channels and never access each other's relaxations. Scope exit joins every worker before counters
 * or interrupted search evidence are read. On JavaScript the Default dispatcher interleaves workers cooperatively.
 */
internal class ParallelSearch(
    private val count: Int,
    private val factory: (() -> Boolean) -> Relaxation,
    private val stopped: () -> Boolean,
    private val score: Map<Int, Rational>,
    private val publish: (List<BranchAndBound.Node>, BranchAndBound.Incumbent?) -> Unit,
) {
    private val engines = mutableListOf<BranchAndBound>()
    private val open = mutableListOf(BranchAndBound.Node(emptyList(), null, null))
    private val active = mutableMapOf<Int, BranchAndBound.Node>()
    private var best: BranchAndBound.Incumbent? = null

    /** Searches until every pending and active node is discharged, or certified unboundedness ends the proof. */
    suspend fun maximize(): BranchAndBound.Outcome =
        coroutineScope {
            val tasks = List(count) { Channel<Pair<BranchAndBound.Node, BranchAndBound.Incumbent?>>(1) }
            val results = Channel<Pair<Int, SearchExpansion>>(count)
            val jobs =
                List(count) { index ->
                    lateinit var worker: Job
                    val probe = { stopped() || !worker.isActive }
                    val engine = BranchAndBound(factory(probe), probe)
                    engines += engine
                    worker =
                        launch(Dispatchers.Default, start = CoroutineStart.LAZY) {
                            for ((node, incumbent) in tasks[index]) {
                                val result =
                                    try {
                                        engine.expand(node, score, incumbent)
                                    } catch (stop: SimplexStopped) {
                                        currentCoroutineContext().ensureActive()
                                        throw stop
                                    }
                                results.send(index to result)
                            }
                        }
                    worker
                }
            jobs.forEach { it.start() }
            try {
                while (open.isNotEmpty() || active.isNotEmpty()) {
                    if (stopped() || !currentCoroutineContext().isActive) throw SimplexStopped()
                    dispatch(tasks)
                    if (active.isEmpty()) break
                    val (index, result) = results.receive()
                    // Publish improvements before retiring the node so interrupted bounds always cover all work.
                    result.incumbent?.let { found -> if (best?.let { found.score > it.score } != false) best = found }
                    if (result.unbounded) return@coroutineScope BranchAndBound.Outcome.Unbounded
                    active.remove(index)
                    open += result.children
                    publish(open.toList() + active.values, best)
                }
                best?.let { BranchAndBound.Outcome.Optimal(it) } ?: BranchAndBound.Outcome.Infeasible
            } finally {
                jobs.forEach { it.cancel() }
                tasks.forEach { it.close() }
                results.close()
            }
        }

    /** Assigns best-bound nodes to idle workers, pruning only against a certified shared incumbent. */
    private suspend fun dispatch(tasks: List<Channel<Pair<BranchAndBound.Node, BranchAndBound.Incumbent?>>>) {
        for (index in tasks.indices) {
            if (index in active) continue
            while (open.isNotEmpty()) {
                // shortcut: the best-bound pool is scanned; replace with a heap when large-tree measurements justify it.
                val node = open.removeAt(open.indices.maxBy { open[it].bound ?: DeltaRational.ZERO })
                if (best?.let { incumbent -> node.bound?.let { it <= incumbent.score } } == true) continue
                active[index] = node
                publish(open.toList() + active.values, best)
                tasks[index].send(node to best)
                break
            }
        }
    }

    /** Sums isolated counters after all workers have joined, retaining root preparation work. */
    fun statistics(root: Map<String, String>): Map<String, String> {
        val counters = listOf(root) + engines.map { it.statistics() }
        return counters.flatMap { it.keys }.toSet().filter { it != "workers" }.associateWith { key ->
            counters.sumOf { it[key]?.toLong() ?: 0L }.toString()
        } + mapOf("workers" to count.toString())
    }
}
