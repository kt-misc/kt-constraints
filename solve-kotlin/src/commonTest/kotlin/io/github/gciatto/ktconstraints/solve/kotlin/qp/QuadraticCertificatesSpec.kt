package io.github.gciatto.ktconstraints.solve.kotlin.qp

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class QuadraticCertificatesSpec :
    FunSpec({
        fun values(vararg n: Int) = n.map { Rational.of(it) }

        test("qp-certificates/optimal-certificate-checks-primal-dual-signs-stationarity-and-complementarity") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        add(x ge 2)
                        minimize(x.square())
                    },
                )
            QuadraticCertificates.optimal(program, values(2), values(4), emptyList()) shouldBe true
            QuadraticCertificates.optimal(program, values(2), values(-4), emptyList()) shouldBe false
            QuadraticCertificates.optimal(program, values(1), values(2), emptyList()) shouldBe false
            QuadraticCertificates.optimal(program, values(3), values(6), emptyList()) shouldBe false
            QuadraticCertificates.optimal(program, values(2), values(3), emptyList()) shouldBe false
            QuadraticCertificates.optimal(program, emptyList(), values(4), emptyList()) shouldBe false
        }

        test("qp-certificates/negative-multiplier-is-rejected-even-when-every-other-kkt-condition-holds") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        add(x le 2)
                        minimize(x.square())
                    },
                )
            QuadraticCertificates.optimal(program, values(2), values(-4), emptyList()) shouldBe false
        }

        test("qp-certificates/infeasible-stationary-point-is-rejected-even-with-zero-complementary-multipliers") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        add(x ge 2)
                        minimize((x - 1).square())
                    },
                )
            QuadraticCertificates.optimal(program, values(1), values(0), emptyList()) shouldBe false
        }

        test("qp-certificates/equalities-have-unrestricted-multipliers") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        add(x eq 2)
                        minimize(x.square())
                    },
                )
            QuadraticCertificates.optimal(program, values(2), emptyList(), values(-4)) shouldBe true
            QuadraticCertificates.optimal(program, values(2), emptyList(), values(4)) shouldBe false
        }

        test("qp-certificates/two-sided-inequalities-enforce-multiplier-order-and-recession-signs") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        add(x ge 2)
                        add(x le 5)
                        minimize(x.square())
                    },
                )
            QuadraticCertificates.optimal(program, values(2), values(4, 0), emptyList()) shouldBe true
            QuadraticCertificates.optimal(program, values(2), values(0, 4), emptyList()) shouldBe false
            QuadraticCertificates.unbounded(program, values(2), values(1)) shouldBe false
            QuadraticCertificates.unbounded(program, values(1), values(-1)) shouldBe false
        }

        test("qp-certificates/maximization-normalizes-curvature-and-linear-terms-together") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        maximize(-x.square() + x * 6)
                    },
                )
            QuadraticCertificates.optimal(program, values(3), emptyList(), emptyList()) shouldBe true
            QuadraticCertificates.optimal(program, values(-3), emptyList(), emptyList()) shouldBe false
            val nonconvex =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        maximize(x.square())
                    },
                )
            QuadraticCertificates.optimal(nonconvex, values(0), emptyList(), emptyList()) shouldBe false
        }

        test("qp-certificates/unbounded-rays-must-be-feasible-improving-and-in-the-hessian-kernel") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        val y = realVar("y")
                        add(y ge 0)
                        minimize(x.square() - y * 2)
                    },
                )
            QuadraticCertificates.unbounded(program, values(0, 0), values(0, 1)) shouldBe true
            QuadraticCertificates.unbounded(program, values(0, 0), values(1, 1)) shouldBe false
            QuadraticCertificates.unbounded(program, values(0, 0), values(0, -1)) shouldBe false
            QuadraticCertificates.unbounded(program, values(0, -1), values(0, 1)) shouldBe false
            QuadraticCertificates.unbounded(program, values(0, 0), values(0, 0)) shouldBe false
        }

        test("qp-certificates/farkas-vectors-include-equalities-and-inequalities") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        add(x ge 0)
                        add(x eq -1)
                        minimize(x.square())
                    },
                )
            QuadraticCertificates.infeasible(program, values(1), values(1)) shouldBe true
            QuadraticCertificates.infeasible(program, values(-1), values(-1)) shouldBe false
            QuadraticCertificates.infeasible(program, values(1), values(0)) shouldBe false
        }

        test("qp-certificates/off-diagonal-hessian-entries-participate-symmetrically") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        val y = realVar("y")
                        minimize((x + y - 1).square())
                    },
                )
            QuadraticCertificates.optimal(program, values(0, 1), emptyList(), emptyList()) shouldBe true
            QuadraticCertificates.optimal(program, values(1, 1), emptyList(), emptyList()) shouldBe false
            QuadraticCertificates.unbounded(program, values(0, 1), values(1, -1)) shouldBe false
        }

        test("qp-certificates/non-psd-minimization-rejects-a-stationary-point") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        val y = realVar("y")
                        minimize(x.square() - y.square())
                    },
                )
            QuadraticCertificates.optimal(program, values(0, 0), emptyList(), emptyList()) shouldBe false
        }

        test("qp-certificates/maximization-recession-direction-follows-the-original-objective") {
            val program =
                QuadraticProgram.of(
                    ConstraintModel.of {
                        val x = realVar("x")
                        maximize(x * 2)
                    },
                )
            QuadraticCertificates.unbounded(program, values(0), values(1)) shouldBe true
            QuadraticCertificates.unbounded(program, values(0), values(-1)) shouldBe false
        }

        test("qp-certificates/strict-rows-and-integer-columns-are-rejected-by-all-checks") {
            val programs =
                listOf(
                    QuadraticProgram.of(
                        ConstraintModel.of {
                            val x = realVar("x")
                            add(x lt 1)
                            minimize(x.square())
                        },
                    ),
                    QuadraticProgram.of(
                        ConstraintModel.of {
                            val x = intVar("x", 0..2)
                            minimize(x.square())
                        },
                    ),
                )
            programs.forEach { program ->
                QuadraticCertificates.optimal(program, values(0), emptyList(), emptyList()) shouldBe false
                QuadraticCertificates.unbounded(program, values(0), values(1)) shouldBe false
                QuadraticCertificates.infeasible(program, emptyList(), emptyList()) shouldBe false
            }
        }
    })
