package io.github.gciatto.ktconstraints.solve.spi.incremental

import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.ConstraintSolver
import io.github.gciatto.ktconstraints.solve.incremental.IncrementalConstraintSolver
import io.github.gciatto.ktconstraints.solve.incremental.IncrementalSession

/** Owns re-solving sessions over a batch solver, including their lifetime. */
internal class ResolvingSolver(
    private val solver: ConstraintSolver,
    private val validate: (ConstraintModel) -> Unit,
) : ConstraintSolver by solver,
    IncrementalConstraintSolver {
    private val sessions = mutableListOf<ResolvingSession>()
    private var closed = false

    override fun openSession(model: ConstraintModel): IncrementalSession {
        check(!closed) { "Solver is closed" }
        return ResolvingSession(model, descriptor, validate, solver::solve).also { sessions += it }
    }

    override fun close() {
        if (closed) return
        closed = true
        sessions.forEach { it.close() }
        solver.close()
    }
}
