package io.github.gciatto.ktconstraints.solve.spi.algebra

import io.github.gciatto.ktconstraints.core.Expr
import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.core.Variable
import io.github.gciatto.ktconstraints.core.bool.BoolExpr
import io.github.gciatto.ktconstraints.core.bool.BoolToInt
import io.github.gciatto.ktconstraints.core.bool.BoolVar
import io.github.gciatto.ktconstraints.core.integer.IntExpr
import io.github.gciatto.ktconstraints.core.integer.IntLiteral
import io.github.gciatto.ktconstraints.core.integer.IntVar
import io.github.gciatto.ktconstraints.core.integer.arithmetic.LinearSum
import io.github.gciatto.ktconstraints.core.integer.relation.IntEquality
import io.github.gciatto.ktconstraints.core.integer.relation.IntLessOrEqual
import io.github.gciatto.ktconstraints.core.integer.relation.IntLessThan
import io.github.gciatto.ktconstraints.core.real.RealExpr
import io.github.gciatto.ktconstraints.core.real.RealLiteral
import io.github.gciatto.ktconstraints.core.real.RealVar
import io.github.gciatto.ktconstraints.core.real.relation.RealEquality
import io.github.gciatto.ktconstraints.core.real.relation.RealLessOrEqual
import io.github.gciatto.ktconstraints.core.real.relation.RealLessThan
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.model.ConstraintScope
import io.github.gciatto.ktconstraints.model.isReal
import org.gciatto.kt.math.BigInteger

/** Exact objective reformulation using hidden auxiliaries; original variables, rows and outputs retain their meaning. */
object QuadraticLinearization {
    private const val MAX_AUXILIARIES = 10_000

    /**
     * Replaces a quadratic objective by an exactly equivalent linear objective, or returns null for affine objectives,
     * non-affine constraint sides, unsupported products, missing finite bounds or an excessive auxiliary count.
     * Real bounds are read only from top-level, single-variable affine relations. No solver is invoked.
     */
    fun of(model: ConstraintModel): ConstraintModel? {
        val objective = model.objective ?: return null
        val index = model.variables.withIndex().associate { it.value.id to it.index }
        val normalizer = PolynomialNormalizer(index::get)
        val polynomial = normalizer.polynomial(objective.expression) ?: return null
        if (polynomial.isAffine) return null
        val rows = mutableListOf<Pair<BoolExpr, Affine>>()
        for (constraint in model.constraints) {
            when (constraint) {
                is IntEquality, is IntLessOrEqual, is IntLessThan,
                is RealEquality, is RealLessOrEqual, is RealLessThan,
                -> Unit
                else -> return null
            }
            val sides = constraint.children.map { normalizer.polynomial(it) ?: return null }
            if (sides.any { !it.isAffine }) return null
            rows += constraint to (sides[0].linear - sides[1].linear)
        }
        val bounds = model.variables.mapIndexed { i, variable -> bounds(variable, i, rows) }
        var count = 0
        val expanded = hashSetOf<Int>()
        for ((i, j) in polynomial.quadratic.keys) {
            val b = factor(model, i, j) ?: return null
            val x = if (b == i) j else i
            if (bounds[x] == null) return null
            if (binary(model.variables[b])) {
                if (i != j) count++
            } else {
                val variable = model.variables[b] as IntVar
                val bits = (variable.domain.max!! - variable.domain.min!!).bitLength
                if (bits > MAX_AUXILIARIES) return null
                count += bits
                if (expanded.add(b)) count += bits
            }
            if (count > MAX_AUXILIARIES) return null
        }
        return Builder(model, bounds).build(polynomial)
    }

    private fun factor(
        model: ConstraintModel,
        i: Int,
        j: Int,
    ): Int? {
        val left = model.variables[i]
        val right = model.variables[j]
        if (binary(left)) return i
        if (binary(right)) return j
        if (left !is IntVar || right !is IntVar) return null
        val leftMin = left.domain.min ?: return null
        val rightMin = right.domain.min ?: return null
        return if (left.domain.max!! - leftMin <= right.domain.max!! - rightMin) i else j
    }

    private fun binary(variable: Variable): Boolean =
        when (variable) {
            is BoolVar -> true
            is IntVar -> variable.domain.min?.let { it >= BigInteger.ZERO && variable.domain.max!! <= BigInteger.ONE } == true
            else -> false
        }

    private fun bounds(
        variable: Variable,
        index: Int,
        rows: List<Pair<BoolExpr, Affine>>,
    ): Pair<Rational, Rational>? {
        if (variable is BoolVar) return Rational.ZERO to Rational.ONE
        if (variable is IntVar) {
            return variable.domain.min?.let { Rational.of(it) to Rational.of(variable.domain.max!!) }
        }
        if (variable !is RealVar) return null
        var lower: Rational? = null
        var upper: Rational? = null
        for ((constraint, row) in rows) {
            if (row.terms.size != 1 || index !in row.terms) continue
            val coefficient = row.terms.getValue(index)
            val bound = -row.constant / coefficient
            val equality = constraint is RealEquality
            if (equality || coefficient < Rational.ZERO) lower = lower?.let { maxOf(it, bound) } ?: bound
            if (equality || coefficient > Rational.ZERO) upper = upper?.let { minOf(it, bound) } ?: bound
        }
        return lower?.let { l -> upper?.takeIf { l <= it }?.let { l to it } }
    }

    private fun integer(variable: Variable): IntExpr =
        when (variable) {
            is BoolVar -> BoolToInt(variable)
            is IntVar -> variable
            else -> error("Expected an integer variable")
        }

    private fun real(expression: Expr): RealExpr =
        when (expression) {
            is IntExpr -> expression.asRealExpr()
            is RealExpr -> expression
            else -> error("Expected a numeric expression")
        }

    private class Builder(
        private val model: ConstraintModel,
        private val bounds: List<Pair<Rational, Rational>?>,
    ) {
        private val names = model.variables.mapTo(hashSetOf()) { it.name }
        private var nextName = 0
        private val expansions = mutableMapOf<Int, List<Pair<IntVar, BigInteger>>>()

        private fun name(): String {
            var candidate: String
            do {
                candidate = "__ktconstraints_quadratic_${nextName++}"
            } while (!names.add(candidate))
            return candidate
        }

        fun build(polynomial: Polynomial): ConstraintModel =
            model.extend {
                val terms =
                    polynomial.linear.terms
                        .map { (i, c) -> expression(model.variables[i]) to c }
                        .toMutableList()
                for ((pair, coefficient) in polynomial.quadratic) {
                    val (i, j) = pair
                    val b = requireNotNull(factor(model, i, j))
                    val x = if (b == i) j else i
                    val product =
                        when {
                            !binary(model.variables[b]) -> boundedProduct(b, x)
                            i == j -> integer(model.variables[i])
                            else -> product(integer(model.variables[b]), model.variables[x], bounds[x]!!)
                        }
                    terms += product to coefficient
                }
                val objective = model.objective!!
                if (!objective.isReal) {
                    val sum =
                        LinearSum(
                            terms.map { it.first as IntExpr },
                            terms.map { it.second.numerator },
                            polynomial.linear.constant.numerator,
                        )
                    if (objective.maximize) maximize(sum) else minimize(sum)
                } else {
                    val sum =
                        terms.fold(RealLiteral(polynomial.linear.constant) as RealExpr) { total, (term, coefficient) ->
                            total + real(term) * coefficient
                        }
                    if (objective.maximize) maximize(sum) else minimize(sum)
                }
                project(*model.outputVariables.toTypedArray())
            }

        private fun expression(variable: Variable): Expr = if (variable is RealVar) variable else integer(variable)

        private fun ConstraintScope.boundedProduct(
            factor: Int,
            other: Int,
        ): IntExpr {
            val x = model.variables[factor] as IntVar
            val y = model.variables[other] as IntVar
            val lower = x.domain.min!!
            val bits =
                expansions.getOrPut(factor) {
                    val weights = List((x.domain.max!! - lower).bitLength) { BigInteger.ONE shl it }
                    val variables = weights.map { intVar(name(), 0..1) }
                    add(LinearSum(variables, weights, lower) eq x)
                    variables.zip(weights)
                }
            val products = bits.map { (bit, _) -> product(bit, y, bounds[other]!!) as IntExpr }
            return LinearSum(listOf(y) + products, listOf(lower) + bits.map { it.second })
        }

        private fun ConstraintScope.product(
            b: IntExpr,
            variable: Variable,
            bounds: Pair<Rational, Rational>,
        ): Expr {
            val (lower, upper) = bounds
            if (variable is RealVar) {
                val z = realVar(name())
                val indicator = b.asRealExpr()
                add(z ge indicator * lower)
                add(z le indicator * upper)
                add(z ge variable - (RealLiteral(Rational.ONE) - indicator) * upper)
                add(z le variable - (RealLiteral(Rational.ONE) - indicator) * lower)
                return z
            }
            val x = integer(variable)
            val z = intVar(name(), minOf(BigInteger.ZERO, lower.numerator), maxOf(BigInteger.ZERO, upper.numerator))
            if (binary(variable)) {
                add(z le b)
                add(z le x)
                add(z ge b + x - 1)
            } else {
                add(z ge b * lower.numerator)
                add(z le b * upper.numerator)
                add(z ge x - (IntLiteral(1) - b) * upper.numerator)
                add(z le x - (IntLiteral(1) - b) * lower.numerator)
            }
            return z
        }
    }
}
