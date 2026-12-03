package io.github.gciatto.ktconstraints.solve.auto

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.core.global.counting.AllDifferent
import io.github.gciatto.ktconstraints.core.integer.IntLiteral
import io.github.gciatto.ktconstraints.core.integer.arithmetic.IntSum
import io.github.gciatto.ktconstraints.core.integer.relation.IntLessOrEqual
import io.github.gciatto.ktconstraints.core.real.RealLiteral
import io.github.gciatto.ktconstraints.core.real.relation.RealLessThan
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.solve.spi.ranking.RankingPolicy
import io.github.gciatto.ktconstraints.solve.spi.withSolver
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.gciatto.kt.math.BigInteger

/** The bundled JVM routes answer in benchmark order; the feature-based default policy remains available. */
class AutoBackendJvmSpec :
    FunSpec({
        fun linear() =
            ConstraintModel.of {
                val x = intVar("x", 0..9)
                val y = intVar("y", 0..9)
                add(IntLessOrEqual(IntSum(x, y), IntLiteral(10)))
                maximize(IntSum(x, IntSum(x, y)))
            }

        fun globals() = ConstraintModel.of { add(AllDifferent(List(3) { intVar("x$it", 0..2) })) }

        fun reals() = ConstraintModel.of { add(RealLessThan(RealLiteral(Rational.of(1, 2)), realVar("r"))) }

        test("defaults/jvm-registration-order-follows-the-recorded-benchmarks") {
            DefaultBackends.load().take(8).map { it.descriptor.id } shouldBe
                listOf(
                    "cp-sat/direct",
                    "choco/direct",
                    "kotlin/direct",
                    "ojalgo/direct",
                    "z3/direct",
                    "scip/or-tools",
                    "highs/or-tools",
                    "highs/direct",
                )
        }

        test("defaults/jvm-feature-policy-ranks-routes-by-model-features") {
            AutoBackend.load().use { loaded ->
                loaded.registry
                    .rank(linear())
                    .best.backend.descriptor.id shouldBe "scip/or-tools"
                loaded.registry
                    .rank(globals())
                    .best.backend.descriptor.id shouldBe "cp-sat/direct"
                loaded.registry
                    .rank(reals())
                    .best.backend.descriptor.id shouldBe "z3/direct"
            }
        }

        test("defaults/jvm-tries-routes-in-benchmark-order") {
            AutoBackend.load().use { auto ->
                auto.withSolver { it.solve(linear()) }.descriptor.id shouldBe "kotlin/direct"
                auto.withSolver { it.solve(reals()) }.descriptor.id shouldBe "kotlin/direct"
            }
        }

        test("defaults/explicit-registration-policy-keeps-the-global-order") {
            AutoBackend.load(AutoStrategy.Fallback, RankingPolicy.REGISTRATION_ORDER).use { auto ->
                auto.withSolver { it.solve(linear()) }.descriptor.id shouldBe "cp-sat/direct"
            }
        }

        test("defaults/auto-backend-proves-an-optimum") {
            val result = AutoBackend.load().use { auto -> auto.withSolver { it.solve(linear()) } }
            result.status shouldBe SolveStatus.OPTIMAL
            result.objectiveValue shouldBe BigInteger.of(19)
        }
    })
