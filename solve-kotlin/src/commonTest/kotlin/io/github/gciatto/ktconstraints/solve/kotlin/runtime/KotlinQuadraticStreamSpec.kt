package io.github.gciatto.ktconstraints.solve.kotlin.runtime

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.core.integer.IntToReal
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.kotlin.KotlinBackend
import io.github.gciatto.ktconstraints.solve.kotlin.lp.Relaxation
import io.github.gciatto.ktconstraints.solve.kotlin.lp.SimplexStopped
import io.github.gciatto.ktconstraints.solve.kotlin.qp.QuadraticRelaxation
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.solve.result.TerminationReason
import io.github.gciatto.ktconstraints.solve.stream.SolutionFound
import io.github.gciatto.ktconstraints.solve.stream.SolveCompleted
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

/** An uncertified QP node preserves incumbents and bounds without claiming optimality. */
class KotlinQuadraticStreamSpec :
    FunSpec({
        for (withIncumbent in listOf(false, true)) {
            test("miqp-stream/unknown-node-with-incumbent-$withIncumbent") {
                val model =
                    ConstraintModel.of {
                        val x = IntToReal(intVar("x", 0..5))
                        minimize((x - Rational.of(12, 5)).square())
                    }
                val delegate = QuadraticRelaxation(QuadraticProgram.of(model))
                var calls = 0
                val relaxation =
                    object : Relaxation by delegate {
                        /** Simulates an uncertified root or child, retaining real QP evidence for the root when requested. */
                        override suspend fun solve(
                            score: Map<Int, Rational>,
                            bounds: List<Relaxation.Tightening>,
                            feasibility: Boolean,
                        ): Relaxation.Result {
                            if (!withIncumbent || calls++ > 0) throw SimplexStopped()
                            return delegate.solve(score, bounds, feasibility)
                        }
                    }
                KotlinQuadraticStream(
                    model,
                    SolveOptions.DEFAULT,
                    KotlinBackend().descriptor,
                    {},
                    QuadraticProgram.of(model),
                    relaxation = relaxation,
                ).use { stream ->
                    if (withIncumbent) {
                        stream.next().shouldBeInstanceOf<SolutionFound>().realObjectiveValue shouldBe Rational.of(4, 25)
                    }
                    val result = stream.next().shouldBeInstanceOf<SolveCompleted>().result
                    result.status shouldBe if (withIncumbent) SolveStatus.FEASIBLE else SolveStatus.UNKNOWN
                    result.terminationReason shouldBe TerminationReason.RESOURCE_LIMIT
                    result.realBestBound shouldBe if (withIncumbent) Rational.ZERO else null
                    result.metadata.statistics["technique"] shouldBe "branch-and-bound"
                    stream.next() shouldBe null
                }
            }
        }

        test("miqp-stream/integer-objective-keeps-integer-result-fields") {
            val model =
                ConstraintModel.of {
                    val x = intVar("x", 0..5)
                    minimize((x * 2 - 5).square())
                }
            val result = KotlinBackend().createSolver().use { it.solve(model) }
            result.status shouldBe SolveStatus.OPTIMAL
            result.objectiveValue.toString() shouldBe "1"
            result.bestBound shouldBe result.objectiveValue
            result.realObjectiveValue shouldBe null
            result.metadata.statistics["technique"] shouldBe "branch-and-bound"
        }
    })
