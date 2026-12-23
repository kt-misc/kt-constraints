package io.github.gciatto.ktconstraints.solve.linear

import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.spi.algebra.Convexity
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Whether optimizing a quadratic program is a convex problem. */
class QuadraticConvexitySpec :
    FunSpec({
        test("convexity/minimizing-convex-and-maximizing-concave-objectives-is-convex") {
            fun program(
                maximize: Boolean,
                sign: Long,
            ) = QuadraticProgram.of(
                ConstraintModel.of {
                    val x = realVar("x")
                    val y = realVar("y")
                    val f = ((x - y).square() + x) * sign
                    if (maximize) maximize(f) else minimize(f)
                },
            )
            program(maximize = false, sign = 1).convexity shouldBe Convexity.CONVEX
            program(maximize = false, sign = 1).isConvex shouldBe true
            program(maximize = true, sign = 1).isConvex shouldBe false
            program(maximize = true, sign = -1).convexity shouldBe Convexity.CONCAVE
            program(maximize = true, sign = -1).isConvex shouldBe true
            program(maximize = false, sign = -1).isConvex shouldBe false
            val satisfaction = QuadraticProgram.of(ConstraintModel.of { add(realVar("x") le 1) })
            satisfaction.convexity shouldBe Convexity.LINEAR
            satisfaction.isConvex shouldBe true
        }
    })
