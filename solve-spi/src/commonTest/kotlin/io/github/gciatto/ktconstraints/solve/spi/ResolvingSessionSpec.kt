package io.github.gciatto.ktconstraints.solve.spi

import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.BackendOptions
import io.github.gciatto.ktconstraints.solve.NumericTolerance
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.SolverDescriptor
import io.github.gciatto.ktconstraints.solve.assignment.Assignment
import io.github.gciatto.ktconstraints.solve.incremental.CheckStatus
import io.github.gciatto.ktconstraints.solve.result.SolveMetadata
import io.github.gciatto.ktconstraints.solve.result.SolveResult
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.solve.result.TerminationReason
import io.github.gciatto.ktconstraints.solve.spi.incremental.ResolvingSession
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withTests
import io.kotest.matchers.shouldBe
import org.gciatto.kt.math.BigInteger

/** Snapshot adapters preserve options and evidence without fabricating assumption cores. */
class ResolvingSessionSpec :
    FunSpec({
        test("check-preserves-a-witness-and-its-interrupted-termination") {
            val descriptor = SolverDescriptor("recording", "direct", emptySet())
            ResolvingSession(ConstraintModel.empty(), descriptor, {}, { _, _ ->
                SolveResult(SolveStatus.FEASIBLE, Assignment.empty(), descriptor, TerminationReason.RESOURCE_LIMIT)
            }).use { session ->
                val result = session.check()
                result.status shouldBe CheckStatus.SATISFIABLE
                result.terminationReason shouldBe TerminationReason.RESOURCE_LIMIT
            }
        }

        withTests(nameFn = { "check-evidence/$it" }, SolveStatus.entries) { status ->
            val descriptor = SolverDescriptor("recording", "direct", emptySet())
            val assignment = if (status == SolveStatus.FEASIBLE || status == SolveStatus.OPTIMAL) Assignment.empty() else null
            val options =
                SolveOptions(
                    timeoutMillis = 123,
                    solutionLimit = 2,
                    backendOptions = listOf(object : BackendOptions {}),
                    numericTolerance = NumericTolerance(),
                )
            val metadata = SolveMetadata(listOf("engine evidence"))
            ResolvingSession(ConstraintModel.empty(), descriptor, {}, { snapshot, actual ->
                snapshot.objective shouldBe null
                actual shouldBe options
                SolveResult(
                    status,
                    assignment,
                    descriptor,
                    metadata = metadata,
                    objectiveValue =
                        if (status ==
                            SolveStatus.OPTIMAL
                        ) {
                            BigInteger.ZERO
                        } else {
                            null
                        },
                )
            }).use { session ->
                val result = session.check(emptyList(), options)
                result.status shouldBe
                    when (status) {
                        SolveStatus.FEASIBLE, SolveStatus.OPTIMAL -> CheckStatus.SATISFIABLE
                        SolveStatus.INFEASIBLE -> CheckStatus.UNSATISFIABLE
                        else -> CheckStatus.UNKNOWN
                    }
                result.unsatCore shouldBe null
                result.metadata shouldBe metadata
                result.descriptor shouldBe descriptor
            }
        }
    })
