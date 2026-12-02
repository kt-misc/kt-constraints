package io.github.gciatto.ktconstraints.test.solve.benchmark

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.core.integer.IntToReal
import io.github.gciatto.ktconstraints.core.real.RealExpr
import io.github.gciatto.ktconstraints.core.real.RealLiteral
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import kotlin.random.Random

/** Convex rational QP and MIQP families with known optima from KKT pairs, rounding or budget DP. */
object QuadraticCatalogue {
    private const val SEED = 23
    private const val SEED_STRIDE = 7919

    /** Builders at [scale] and [seed], keeping construction outside the solve measurement. */
    fun builders(
        scale: Int = 1,
        seed: Int = 0,
    ): List<() -> BenchmarkInstance> {
        require(scale > 0)
        return listOf(
            { plantedQp(8 * scale, seed) },
            { leastSquares(8 * scale, seed) },
            { portfolio(8 * scale, seed) },
            { smallMiqp(scale + 1, seed) },
            { integerLots(8 + 2 * scale, seed) },
        )
    }

    /** Every family varies with the seed. */
    val SEEDED: Set<String> = setOf("qp-planted", "least-squares", "portfolio", "miqp-small", "integer-lots")

    /**
     * Positive-definite QP: a diagonal plus rank-one quadratic centred at x*, with positive linear costs on the
     * first half of the columns, whose lower bounds are active. Those costs are the planted KKT multipliers.
     * The remaining lower bounds and every upper bound are slack; the known optimum is the constant offset.
     */
    fun plantedQp(
        n: Int,
        seed: Int = 0,
    ): BenchmarkInstance {
        require(n > 0 && seed >= 0)
        val random = Random(SEED + n + SEED_STRIDE * seed)
        val target = point(n, seed)
        val diagonal = List(n) { coefficient(random) }
        val factor = List(n) { coefficient(random) }
        val multipliers = List(n) { if (it < n / 2) coefficient(random) else Rational.ZERO }
        val model =
            ConstraintModel.of {
                val x = List(n) { realVar("x$it") }
                x.forEachIndexed { i, v ->
                    add(v ge if (i < n / 2) target[i] else Rational.ZERO)
                    add(v le 2)
                }
                val delta = x.mapIndexed { i, v -> v - target[i] }
                minimize(
                    sum(delta.mapIndexed { i, d -> d.square() * diagonal[i] + d * multipliers[i] }) +
                        sum(delta.mapIndexed { i, d -> d * factor[i] }).square() + offset(seed),
                )
            }
        return instance("qp-planted", n, model, offset(seed))
    }

    /**
     * Bounded least squares with an interior zero-residual solution. A triangular nonsingular block plus a dense
     * row gives a full-column-rank design matrix, so x* is the unique optimum, independently of any solver.
     */
    fun leastSquares(
        n: Int,
        seed: Int = 0,
    ): BenchmarkInstance {
        require(n > 0 && seed >= 0)
        val random = Random(SEED + 31 * n + SEED_STRIDE * seed)
        val target = point(n, seed)
        val coefficients = List(n) { coefficient(random) }
        val model =
            ConstraintModel.of {
                val x = List(n) { realVar("x$it") }
                x.forEach {
                    add(it ge 0)
                    add(it le 2)
                }
                val delta = x.mapIndexed { i, v -> v - target[i] }
                val residuals = delta.mapIndexed { i, d -> if (i + 1 < n) d + delta[i + 1] * coefficients[i] else d }
                minimize(sum(residuals.map { it.square() }) + sum(delta).square() + offset(seed))
            }
        return instance("least-squares", n, model, offset(seed))
    }

    /**
     * Markowitz risk minus return with a budget equality and nonnegative weights. Risk is diagonal plus rank one;
     * returns are planted so the gradient at the strictly positive budget-normalized x* is a constant vector.
     * Equivalently, centred risk minus lambda times the budget has optimum offset minus lambda.
     */
    fun portfolio(
        n: Int,
        seed: Int = 0,
    ): BenchmarkInstance {
        require(n > 0 && seed >= 0)
        val random = Random(SEED + 59 * n + SEED_STRIDE * seed)
        val raw = point(n, seed)
        val total = raw.fold(Rational.ZERO) { a, b -> a + b }
        val target = raw.map { it / total }
        val diagonal = List(n) { coefficient(random) }
        val factor = List(n) { coefficient(random) }
        val lambda = Rational.of(seed + 2)
        val model =
            ConstraintModel.of {
                val x = List(n) { realVar("w$it") }
                x.forEach { add(it ge 0) }
                add(sum(x) eq 1)
                val delta = x.mapIndexed { i, v -> v - target[i] }
                minimize(
                    sum(delta.mapIndexed { i, d -> d.square() * diagonal[i] }) +
                        sum(delta.mapIndexed { i, d -> d * factor[i] }).square() - sum(x) * lambda + offset(seed),
                )
            }
        return instance("portfolio", n, model, offset(seed) - lambda)
    }

    /**
     * Separable convex MIQP with [n] integer columns in 0..2 and one continuous column. Integer centres are 1/4 or
     * 7/4: rounding to 0 or 2 gives squared distance 1/16, while the continuous square vanishes at 1/3.
     */
    fun smallMiqp(
        n: Int,
        seed: Int = 0,
    ): BenchmarkInstance {
        require(n > 0 && seed >= 0)
        val random = Random(SEED + 101 * n + SEED_STRIDE * seed)
        val weights = List(n) { coefficient(random) }
        val centres = List(n) { Rational.of(if (random.nextBoolean()) 1 else 7, 4) }
        val optimum = weights.fold(offset(seed)) { sum, w -> sum + w * Rational.of(1, 16) }
        val model =
            ConstraintModel.of {
                val x = List(n) { IntToReal(intVar("z$it", 0..2)) }
                val y = realVar("y")
                add(y ge 0)
                add(y le 1)
                minimize(
                    sum(x.mapIndexed { i, v -> (v - centres[i]).square() * weights[i] }) + (y - Rational.of(1, 3)).square() + offset(seed),
                )
            }
        return instance("miqp-small", n + 1, model, optimum)
    }

    /**
     * Integer lots in 0..3 sharing a budget of [n] lots, plus a continuous square minimized at 1/3.
     * Seeded weighted distances to quarter-integer centres are scaled by 16, so a budget-indexed integer DP
     * computes the exact optimum in O(n squared) time independently of a solver. The coupling prevents rounding
     * each coordinate independently; all prefixes of the budget participate in the oracle.
     */
    fun integerLots(
        n: Int,
        seed: Int = 0,
    ): BenchmarkInstance {
        require(n > 0 && seed >= 0)
        val random = Random(SEED + 137 * n + SEED_STRIDE * seed)
        val weights = List(n) { random.nextInt(1, 6) }
        val centres = List(n) { 1 + 2 * random.nextInt(6) }
        val budget = n
        var best = List<Long?>(budget + 1) { if (it == 0) 0L else null }
        for (i in 0 until n) {
            best =
                List(budget + 1) { room ->
                    (0..minOf(3, room))
                        .mapNotNull { lots ->
                            best[room - lots]?.let { previous ->
                                val distance = 4L * lots - centres[i]
                                previous + weights[i] * distance * distance
                            }
                        }.minOrNull()
                }
        }
        val optimum = Rational.of(requireNotNull(best[budget]), 16) + offset(seed)
        val model =
            ConstraintModel.of {
                val x = List(n) { IntToReal(intVar("lot$it", 0..3)) }
                val y = realVar("cash")
                add(y ge 0)
                add(y le 1)
                add(sum(x) eq n)
                minimize(
                    sum(x.mapIndexed { i, v -> (v - Rational.of(centres[i], 4)).square() * Rational.of(weights[i]) }) +
                        (y - Rational.of(1, 3)).square() + offset(seed),
                )
            }
        return instance("integer-lots", n + 1, model, optimum)
    }

    private fun point(
        n: Int,
        seed: Int,
    ) = List(n) { Rational.of(1 + (it + seed) % 3, 4) }

    private fun coefficient(random: Random) = Rational.of(random.nextLong(1, 5), random.nextLong(1, 4))

    private fun offset(seed: Int) = Rational.of(seed + 1, 3)

    private fun instance(
        family: String,
        n: Int,
        model: ConstraintModel,
        optimum: Rational,
    ) = BenchmarkInstance(family, n, model, SolveStatus.OPTIMAL, expectedRealObjective = optimum)

    private fun sum(terms: List<RealExpr>): RealExpr =
        when (terms.size) {
            0 -> RealLiteral(Rational.ZERO)
            1 -> terms.single()
            else -> sum(terms.subList(0, terms.size / 2)) + sum(terms.subList(terms.size / 2, terms.size))
        }
}
