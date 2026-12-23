package io.github.gciatto.ktconstraints.solve.auto
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.ConstraintSolver
import io.github.gciatto.ktconstraints.solve.NumericTolerance
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.SolverDescriptor
import io.github.gciatto.ktconstraints.solve.incremental.IncrementalConstraintSolver
import io.github.gciatto.ktconstraints.solve.incremental.IncrementalSession
import io.github.gciatto.ktconstraints.solve.result.SolveResult
import io.github.gciatto.ktconstraints.solve.spi.exception.UnsupportedModelException
import io.github.gciatto.ktconstraints.solve.spi.incremental.ResolvingSession
import io.github.gciatto.ktconstraints.solve.stream.SolutionStream
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * Solver of an [AutoBackend]: batch solves run the portfolio, enumeration goes to the best enumerating route, and
 * sessions rank each active snapshot and retain eligible native route sessions across calls.
 */
@OptIn(ExperimentalAtomicApi::class)
internal class AutoSolver(
    override val descriptor: SolverDescriptor,
    private val portfolio: Portfolio,
    private val strategy: AutoStrategy,
) : IncrementalConstraintSolver {
    private val owned = AtomicReference(emptySet<AutoCloseable>())
    private val active = AtomicReference(emptySet<Job>())
    private val closed = AtomicBoolean(false)

    override suspend fun solve(
        model: ConstraintModel,
        options: SolveOptions,
    ): SolveResult {
        check(!closed.load()) { "Solver is closed" }
        return coroutineScope {
            val job = checkNotNull(currentCoroutineContext()[Job])
            update { it + job }
            try {
                if (closed.load()) job.cancel()
                currentCoroutineContext().ensureActive()
                when (strategy) {
                    AutoStrategy.Fallback -> portfolio.fallback(model, options)
                    is AutoStrategy.Race -> portfolio.race(model, options, strategy.parallelism)
                }
            } finally {
                update { it - job }
            }
        }
    }

    override fun solutions(
        model: ConstraintModel,
        options: SolveOptions,
    ): SolutionStream {
        check(!closed.load()) { "Solver is closed" }
        val solver = portfolio.enumerator(model, options).createSolver()
        val stream = runCatching { OwningStream(solver.solutions(model, options), solver) }.onFailure { solver.close() }.getOrThrow()
        own(stream)
        return stream
    }

    override fun openSession(model: ConstraintModel): IncrementalSession {
        check(!closed.load()) { "Solver is closed" }
        val routes = SessionRoutes()
        val session =
            ResolvingSession(
                model,
                descriptor,
                validate = { snapshot ->
                    val report =
                        portfolio.support(
                            snapshot,
                            SolveOptions(
                                timeoutMillis = 10_000,
                                numericTolerance =
                                    io.github.gciatto.ktconstraints.solve
                                        .NumericTolerance(),
                            ),
                        )
                    if (!report.isSupported) throw UnsupportedModelException(report)
                },
                solve = { snapshot, options ->
                    when (strategy) {
                        AutoStrategy.Fallback -> portfolio.fallback(snapshot, options, routes)
                        is AutoStrategy.Race -> portfolio.race(snapshot, options, strategy.parallelism, routes)
                    }
                },
                onClosed = routes::close,
                checkSnapshot = { snapshot, options ->
                    val result =
                        when (strategy) {
                            AutoStrategy.Fallback -> portfolio.fallback(snapshot, options, routes)
                            is AutoStrategy.Race -> portfolio.race(snapshot, options, strategy.parallelism, routes)
                        }
                    routes.checked(result)
                },
            )
        own(session)
        return session
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        active.load().forEach { it.cancel() }
        owned.exchange(emptySet()).forEach { it.close() }
    }

    private fun own(resource: AutoCloseable) {
        while (true) {
            val current = owned.load()
            if (owned.compareAndSet(current, current + resource)) break
        }
        if (closed.load()) {
            resource.close()
            error("Solver is closed")
        }
    }

    private fun update(change: (Set<Job>) -> Set<Job>) {
        while (true) {
            val current = active.load()
            if (active.compareAndSet(current, change(current))) return
        }
    }

    /** A route's stream that also closes the route's solver. */
    private class OwningStream(
        private val stream: SolutionStream,
        private val solver: ConstraintSolver,
    ) : SolutionStream by stream {
        override fun close() {
            try {
                stream.close()
            } finally {
                solver.close()
            }
        }
    }
}
