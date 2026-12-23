package io.github.gciatto.ktconstraints.solve.spi.incremental

import io.github.gciatto.ktconstraints.solve.incremental.CheckResult
import io.github.gciatto.ktconstraints.solve.incremental.CheckStatus
import io.github.gciatto.ktconstraints.solve.result.SolveResult
import io.github.gciatto.ktconstraints.solve.result.SolveStatus

/** Converts batch evidence without inventing an assumption core or an infeasibility proof. */
fun asCheckResult(result: SolveResult): CheckResult {
    val status =
        when {
            result.assignment != null -> CheckStatus.SATISFIABLE
            result.status == SolveStatus.INFEASIBLE -> CheckStatus.UNSATISFIABLE
            else -> CheckStatus.UNKNOWN
        }
    return CheckResult(
        status,
        result.assignment,
        result.descriptor,
        result.terminationReason,
        metadata = result.metadata,
    )
}
