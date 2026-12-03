package io.github.gciatto.ktconstraints.solve.linear

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.core.integer.IntToReal
import io.github.gciatto.ktconstraints.core.real.RealLiteral
import io.github.gciatto.ktconstraints.core.real.relation.RealLessOrEqual
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Real consent follows source expressions, including real relations without real columns. */
class FloatingPointProgramsSpec :
    FunSpec({
        test("a real relation on integer columns still requires consent") {
            val model =
                ConstraintModel.of {
                    add(RealLessOrEqual(IntToReal(intVar("i", 0..3)), RealLiteral(Rational.ONE)))
                }
            FloatingPointPrograms.reportQuadratic(model, SolveOptions()).unsupported shouldBe listOf(FloatingPointPrograms.TOLERANCE_NEEDED)
        }

        test("a constant real relation still requires consent") {
            val model = ConstraintModel.of { add(RealLessOrEqual(RealLiteral(Rational.ZERO), RealLiteral(Rational.ONE))) }
            FloatingPointPrograms.reportQuadratic(model, SolveOptions()).unsupported shouldBe listOf(FloatingPointPrograms.TOLERANCE_NEEDED)
        }
    })
