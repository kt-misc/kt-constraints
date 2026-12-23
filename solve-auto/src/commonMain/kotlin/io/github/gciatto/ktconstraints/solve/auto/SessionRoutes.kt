package io.github.gciatto.ktconstraints.solve.auto

import io.github.gciatto.ktconstraints.core.Variable
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.model.ConstraintScope
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.SolverCapability
import io.github.gciatto.ktconstraints.solve.incremental.CheckResult
import io.github.gciatto.ktconstraints.solve.incremental.CheckStatus
import io.github.gciatto.ktconstraints.solve.incremental.IncrementalConstraintSolver
import io.github.gciatto.ktconstraints.solve.incremental.IncrementalSession
import io.github.gciatto.ktconstraints.solve.result.SolveResult
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.solve.spi.SolverBackend
import io.github.gciatto.ktconstraints.solve.spi.incremental.asCheckResult
import io.github.gciatto.ktconstraints.solve.spi.withSolver
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/** Retains each selected route's native session; every call's assertions live in a temporary frame. */
@OptIn(ExperimentalAtomicApi::class)
internal class SessionRoutes : AutoCloseable {
    private data class Key(
        val backend: SolverBackend,
        val variables: List<Variable>,
        val output: List<Variable>,
    )

    private data class Owned(
        val solver: IncrementalConstraintSolver,
        val session: IncrementalSession,
    )

    private data class State(
        val sessions: Map<Key, Owned> = emptyMap(),
        val checks: Map<String, CheckResult> = emptyMap(),
        val closed: Boolean = false,
    )

    private val state = AtomicReference(State())

    fun checked(result: SolveResult): CheckResult {
        val previous = update { it.copy(checks = it.checks - result.descriptor.id) }
        val native = previous.checks[result.descriptor.id] ?: return asCheckResult(result)
        return CheckResult(native.status, native.assignment, native.descriptor, native.terminationReason, native.unsatCore, result.metadata)
    }

    private fun owned(
        key: Key,
        create: () -> Owned,
    ): Owned {
        while (true) {
            val current = state.load()
            check(!current.closed) { "Session is closed" }
            current.sessions[key]?.let { return it }
            val fresh = create()
            if (state.compareAndSet(current, current.copy(sessions = current.sessions + (key to fresh)))) return fresh
            fresh.solver.close()
        }
    }

    private inline fun update(change: (State) -> State): State {
        while (true) {
            val current = state.load()
            if (state.compareAndSet(current, change(current))) return current
        }
    }

    suspend fun solve(
        backend: SolverBackend,
        model: ConstraintModel,
        options: SolveOptions,
    ): SolveResult {
        check(!state.load().closed) { "Session is closed" }
        val deadline = Deadline(options.timeoutMillis)
        val capabilities = backend.descriptor.capabilities
        if (SolverCapability.INCREMENTAL_ASSERTIONS !in capabilities ||
            (model.objective != null && SolverCapability.INCREMENTAL_OPTIMIZATION !in capabilities)
        ) {
            return backend.withSolver { it.solve(model, options) }
        }
        val key = Key(backend, model.variables.toList(), model.outputVariables.toList())
        val owned =
            owned(key) {
                val solver = backend.createSolver()
                if (solver !is IncrementalConstraintSolver) {
                    solver.close()
                    throw UnsupportedOperationException("${backend.descriptor.id} has no session implementation")
                }
                val root =
                    ConstraintScope
                        .empty()
                        .apply {
                            model.variables.forEach { declare(it) }
                            project(*model.outputVariables.toTypedArray())
                        }.buildModel()
                runCatching { Owned(solver, solver.openSession(root)) }.onFailure { solver.close() }.getOrThrow()
            }
        val session = owned.session
        val frame = session.push()
        try {
            val objective = model.objective
            if (objective != null) model.constraints.forEach { session.add(it) }
            val remaining = options.copy(timeoutMillis = deadline.remaining())
            if (objective != null) return session.optimize(objective, emptyList(), remaining)
            val result = session.check(model.constraints, remaining)
            update { if (it.closed) it else it.copy(checks = it.checks + (result.descriptor.id to result)) }
            return SolveResult(
                when (result.status) {
                    CheckStatus.SATISFIABLE -> SolveStatus.FEASIBLE
                    CheckStatus.UNSATISFIABLE -> SolveStatus.INFEASIBLE
                    CheckStatus.UNKNOWN -> SolveStatus.UNKNOWN
                },
                result.assignment,
                result.descriptor,
                result.terminationReason,
                metadata = result.metadata,
            )
        } finally {
            if (!state.load().closed) session.popTo(frame)
        }
    }

    override fun close() {
        val previous = update { it.copy(closed = true, sessions = emptyMap(), checks = emptyMap()) }
        previous.sessions.values.forEach { it.solver.close() }
    }
}
