package io.github.gciatto.ktconstraints.solve.spi.algebra

import io.github.gciatto.ktconstraints.core.Expr
import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.core.Variable
import io.github.gciatto.ktconstraints.core.bool.BoolToInt
import io.github.gciatto.ktconstraints.core.bool.BoolVar
import io.github.gciatto.ktconstraints.core.domain.IntDomain
import io.github.gciatto.ktconstraints.core.evaluation.GroundEvaluator
import io.github.gciatto.ktconstraints.core.evaluation.Valuation
import io.github.gciatto.ktconstraints.core.integer.IntExpr
import io.github.gciatto.ktconstraints.core.integer.IntVar
import io.github.gciatto.ktconstraints.core.real.RealExpr
import io.github.gciatto.ktconstraints.core.real.RealVar
import io.github.gciatto.ktconstraints.core.real.relation.RealLessOrEqual
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.gciatto.kt.math.BigInteger

/** Exhaustive equivalence and exact row checks for quadratic reformulations. */
class QuadraticLinearizationSpec :
    FunSpec({
        data class BinaryCase(
            val maximize: Boolean,
            val boolean: Boolean,
            val coefficient: Int,
        )

        for (case in listOf(BinaryCase(false, false, -3), BinaryCase(true, true, 2))) {
            test("linearization/binary-products/$case") {
                val model =
                    ConstraintModel.of {
                        val b = if (case.boolean) BoolToInt(boolVar("b")) else intVar("b", 0..1)
                        val c = intVar("c", 0..1)
                        val objective = b.square() + b * c * case.coefficient + c * b - c + 7
                        if (case.maximize) maximize(objective) else minimize(objective)
                    }
                val result = requireNotNull(QuadraticLinearization.of(model))
                result.variables.size shouldBe model.variables.size + 1
                result.constraints.size shouldBe 3
                result.objective!!.expression.let { it is IntExpr } shouldBe true
                verifyFinite(model, result) { values -> listOf(values[0] * values[1]) }
            }
        }

        for (domain in listOf(IntDomain.of(-2, 2), IntDomain.values(-3, -1, 2))) {
            test("linearization/binary-times-bounded-integer/$domain") {
                val model =
                    ConstraintModel.of {
                        val b = intVar("b", 0..1)
                        val x = intVar("x", domain)
                        add(x le 1, name = "original", annotations = mapOf("source" to "test"))
                        minimize(b * x * -2 + x + 4)
                    }
                val result = requireNotNull(QuadraticLinearization.of(model))
                result.entries.take(model.entries.size) shouldBe model.entries
                verifyFinite(model, result) { values -> listOf(values[0] * values[1]) }
            }
        }

        for (projection in listOf("default", "empty", "selected")) {
            test("linearization/projection-and-collision-free-names/$projection") {
                val model =
                    ConstraintModel.of {
                        val b = intVar("__ktconstraints_quadratic_0", 0..1)
                        val c = intVar("c", 0..1)
                        minimize(b * c)
                        if (projection == "empty") project()
                        if (projection == "selected") project(c)
                    }
                val result = requireNotNull(QuadraticLinearization.of(model))
                result.outputVariables shouldBe model.outputVariables
                result.variables.take(model.variables.size) shouldBe model.variables
                result.variables
                    .map { it.name }
                    .distinct()
                    .size shouldBe result.variables.size
                QuadraticLinearization.of(model)!!.variables.map { it.name } shouldBe result.variables.map { it.name }
            }
        }

        for (fixed in listOf(false, true)) {
            test("linearization/binary-times-real-forces-the-auxiliary/fixed=$fixed") {
                val model =
                    ConstraintModel.of {
                        val b = BoolToInt(boolVar("b"))
                        val x = realVar("x")
                        if (fixed) {
                            add(x eq Rational.of(3, 2))
                        } else {
                            add(x * -2 le 6)
                            add(x * 3 + 1 le 7)
                            add(x ge -4)
                        }
                        maximize((b * x) * Rational.of(-2, 3) + x + Rational.of(1, 7))
                    }
                val result = requireNotNull(QuadraticLinearization.of(model))
                val z = result.variables.last() as RealVar
                val rows = result.constraints.drop(model.constraints.size).map { it as RealLessOrEqual }
                rows.size shouldBe 4
                val index = result.variables.withIndex().associate { it.value.id to it.index }
                val normalizer = PolynomialNormalizer(index::get)
                normalizer.polynomial(result.objective!!.expression)!!.isAffine shouldBe true
                val points =
                    if (fixed) {
                        listOf(
                            Rational.of(3, 2),
                        )
                    } else {
                        listOf(Rational.of(-3), Rational.of(-1, 3), Rational.ZERO, Rational.of(2))
                    }
                for (b in listOf(Rational.ZERO, Rational.ONE)) {
                    for (x in points) {
                        val expected = b * x
                        val bindings = mapOf(model.variables[0] to b, model.variables[1] to x)
                        val lower = mutableListOf<Rational>()
                        val upper = mutableListOf<Rational>()
                        for (row in rows) {
                            val affine = (normalizer.polynomial(row.left)!! - normalizer.polynomial(row.right)!!).linear
                            val coefficient = affine.terms.getValue(index.getValue(z.id))
                            val offset =
                                affine.terms.filterKeys { it != index.getValue(z.id) }.entries.fold(affine.constant) { sum, term ->
                                    sum + term.value * bindings.getValue(result.variables[term.key])
                                }
                            val bound = -offset / coefficient
                            if (coefficient > Rational.ZERO) upper += bound else lower += bound
                        }
                        lower.max() shouldBe expected
                        upper.min() shouldBe expected
                        for (candidate in listOf(expected, expected - Rational.of(1, 19), expected + Rational.of(1, 19))) {
                            val valuation = bindings(bindings + (z to candidate))
                            rows.all { GroundEvaluator.evaluate(it, valuation) } shouldBe (candidate == expected)
                        }
                        value(result.objective!!.expression, bindings(bindings + (z to expected))) shouldBe
                            value(model.objective!!.expression, bindings(bindings))
                    }
                }
            }
        }

        data class IntegerCase(
            val left: IntRange,
            val right: IntRange,
            val maximize: Boolean,
            val square: Boolean = false,
        )

        for (case in listOf(
            IntegerCase(-1..1, -2..2, false),
            IntegerCase(2..3, -1..1, true),
            IntegerCase(-2..0, -1..1, false, square = true),
            IntegerCase(3..3, -1..1, true),
            IntegerCase(0..3, 2..3, false),
        )) {
            test("linearization/bounded-integer-products/$case") {
                val model =
                    ConstraintModel.of {
                        val x = intVar("x", case.left)
                        val y = intVar("y", case.right)
                        val objective = (if (case.square) x.square() else x * y) * -3 + x - y + 5
                        if (case.maximize) maximize(objective) else minimize(objective)
                    }
                val result = requireNotNull(QuadraticLinearization.of(model))
                val factor = if (case.square || case.left.last - case.left.first <= case.right.last - case.right.first) 0 else 1
                val other = if (case.square) factor else 1 - factor
                val range = if (factor == 0) case.left else case.right
                val bits = BigInteger.of(range.last - range.first).bitLength
                result.variables.size shouldBe model.variables.size + 2 * bits
                result.objective!!.expression.let { it is IntExpr } shouldBe true
                verifyFinite(model, result) { values ->
                    val offset = values[factor].numerator - BigInteger.of(range.first)
                    val digits = (0 until bits).map { if (offset.testBit(it)) Rational.ONE else Rational.ZERO }
                    digits + digits.map { it * values[other] }
                }
            }
        }

        test("linearization/reuses-expansions-and-preserves-sparse-domains") {
            val model =
                ConstraintModel.of {
                    val x = intVar("x", IntDomain.values(-2, 0))
                    val y = intVar("y", -1..1)
                    minimize(x * y * -2 + y * x + x.square() + x)
                    project(y)
                }
            val result = requireNotNull(QuadraticLinearization.of(model))
            result.variables.size shouldBe 8
            verifyFinite(model, result) { values ->
                val offset = values[0].numerator + BigInteger.of(2)
                val digits = (0 until 2).map { if (offset.testBit(it)) Rational.ONE else Rational.ZERO }
                digits + digits.map { it * values[1] } + digits.map { it * values[0] }
            }
        }

        test("linearization/refuses-oversized-expansions") {
            val model =
                ConstraintModel.of {
                    val x = intVar("x", BigInteger.ZERO, (BigInteger.ONE shl 5001) - BigInteger.ONE)
                    minimize(x.square())
                }
            QuadraticLinearization.of(model) shouldBe null
            model.variables.size shouldBe 1
        }

        data class Refusal(
            val name: String,
            val build: () -> ConstraintModel,
        )
        for (case in listOf(
            Refusal("no objective") { ConstraintModel.empty() },
            Refusal("affine objective") { ConstraintModel.of { minimize(intVar("x", 0..1) + 1) } },
            Refusal("unbounded real") { ConstraintModel.of { minimize(intVar("b", 0..1) * realVar("x")) } },
            Refusal("real square") {
                ConstraintModel.of {
                    val x = realVar("x")
                    add(x ge 0)
                    add(x le 1)
                    minimize(x.square())
                }
            },
            Refusal("quadratic constraint") {
                ConstraintModel.of {
                    val b = intVar("b", 0..1)
                    add(b.square() le 1)
                    minimize(b.square())
                }
            },
            Refusal("nonlinear sides cancelling") {
                ConstraintModel.of {
                    val b = intVar("b", 0..1)
                    add(b.square() eq b.square())
                    minimize(b.square())
                }
            },
            Refusal("compound constraint") {
                ConstraintModel.of {
                    val b = intVar("b", 0..1)
                    add((b le 1) and (b ge 0))
                    minimize(b.square())
                }
            },
        )) {
            test("linearization/refuses/${case.name}") { QuadraticLinearization.of(case.build()) shouldBe null }
        }
    })

private fun bindings(values: Map<Variable, Rational>): Valuation =
    object : Valuation {
        override fun valueOf(variable: BoolVar): Boolean? = values[variable]?.let { it == Rational.ONE }

        override fun valueOf(variable: IntVar): BigInteger? = values[variable]?.numerator

        override fun valueOf(variable: RealVar): Rational? = values[variable]
    }

private fun value(
    expression: Expr,
    valuation: Valuation,
): Rational =
    when (expression) {
        is IntExpr -> Rational.of(GroundEvaluator.evaluate(expression, valuation))
        is RealExpr -> GroundEvaluator.evaluate(expression, valuation)
        else -> error("Not numeric")
    }

private fun assignments(variables: List<Variable>): List<List<Rational>> =
    variables.fold(listOf(emptyList())) { prefixes, variable ->
        val domain =
            when (variable) {
                is BoolVar -> listOf(Rational.ZERO, Rational.ONE)
                is IntVar ->
                    variable.domain.intervals.flatMap { interval ->
                        (interval.min.toIntExact()..interval.max.toIntExact()).map { Rational.of(it) }
                    }
                else -> error("Not finite")
            }
        prefixes.flatMap { prefix -> domain.map { prefix + it } }
    }

private fun verifyFinite(
    model: ConstraintModel,
    result: ConstraintModel,
    definitions: (List<Rational>) -> List<Rational>,
) {
    val index = result.variables.withIndex().associate { it.value.id to it.index }
    PolynomialNormalizer(index::get).polynomial(result.objective!!.expression)!!.isAffine shouldBe true
    result.outputVariables shouldBe model.outputVariables
    result.objective!!.maximize shouldBe model.objective!!.maximize
    val originalValues = mutableListOf<Rational>()
    val linearValues = mutableListOf<Rational>()
    for (original in assignments(model.variables)) {
        val valuation = bindings(model.variables.zip(original).toMap())
        val feasible = model.constraints.all { GroundEvaluator.evaluate(it, valuation) }
        val derived = definitions(original)
        val full = bindings(result.variables.zip(original + derived).toMap())
        result.constraints.all { GroundEvaluator.evaluate(it, full) } shouldBe feasible
        if (feasible) {
            val expected = value(model.objective!!.expression, valuation)
            originalValues += expected
            value(result.objective!!.expression, full) shouldBe expected
        }
        var extensions = 0
        for (aux in assignments(result.variables.drop(model.variables.size))) {
            val candidate = bindings(result.variables.zip(original + aux).toMap())
            if (result.constraints.all { GroundEvaluator.evaluate(it, candidate) }) {
                aux shouldBe derived
                extensions++
                linearValues += value(result.objective!!.expression, candidate)
            }
        }
        extensions shouldBe if (feasible) 1 else 0
    }
    if (model.objective!!.maximize) {
        linearValues.max() shouldBe originalValues.max()
    } else {
        linearValues.min() shouldBe originalValues.min()
    }
}
