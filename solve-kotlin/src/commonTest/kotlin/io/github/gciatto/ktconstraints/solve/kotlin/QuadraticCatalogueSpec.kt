package io.github.gciatto.ktconstraints.solve.kotlin

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.linear.LinearRelation
import io.github.gciatto.ktconstraints.solve.linear.QuadraticProgram
import io.github.gciatto.ktconstraints.solve.result.SolveStatus
import io.github.gciatto.ktconstraints.test.solve.benchmark.QuadraticCatalogue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Independent exact certificates and solver checks for the quadratic benchmark families. */
class QuadraticCatalogueSpec :
    FunSpec({
        for (seed in 0..2) {
            for (scale in listOf(1, 2, 4)) {
                for (family in 0..2) {
                    test("quadratic-catalogue/KKT-family-$family-scale-$scale-seed-$seed") {
                        val instance = QuadraticCatalogue.builders(scale, seed)[family]()
                        val program = QuadraticProgram.of(instance.model)
                        program.isConvex shouldBe true
                        val n = program.columns.size
                        val raw = List(n) { Rational.of(1 + (it + seed) % 3, 4) }
                        val total = raw.fold(Rational.ZERO) { a, b -> a + b }
                        val point = if (family == 2) raw.map { it / total } else raw
                        val objective = requireNotNull(program.objective)
                        objective.evaluate(point) shouldBe instance.expectedRealObjective
                        val gradient =
                            List(n) { i ->
                                objective.terms.getOrElse(i) { Rational.ZERO } +
                                    (0 until n).fold(Rational.ZERO) { sum, j ->
                                        sum + objective.hessian.getOrElse(minOf(i, j) to maxOf(i, j)) { Rational.ZERO } * point[j]
                                    }
                            }
                        val multipliers =
                            program.rows.map { row ->
                                val activity = row.terms.entries.fold(Rational.ZERO) { sum, (i, c) -> sum + c * point[i] }
                                if (row.relation == LinearRelation.EQUAL) {
                                    activity shouldBe row.rhs
                                    -gradient.first()
                                } else {
                                    (activity <= row.rhs) shouldBe true
                                    val column = row.terms.keys.single()
                                    val multiplier = if (family == 0 && activity == row.rhs) gradient[column] else Rational.ZERO
                                    (multiplier >= Rational.ZERO) shouldBe true
                                    multiplier * (activity - row.rhs) shouldBe Rational.ZERO
                                    multiplier
                                }
                            }
                        for (i in 0 until n) {
                            program.rows.indices.fold(gradient[i]) { sum, row ->
                                sum + multipliers[row] * program.rows[row].terms.getOrElse(i) { Rational.ZERO }
                            } shouldBe Rational.ZERO
                        }
                    }
                }
            }
            test("quadratic-catalogue/MIQP-exhaustive-seed-$seed") {
                val instance = QuadraticCatalogue.smallMiqp(3, seed)
                val program = QuadraticProgram.of(instance.model)
                program.isConvex shouldBe true
                val objective = requireNotNull(program.objective)
                // The continuous column has a strictly convex square, minimized at 1/3 for every integer tuple.
                val continuous = program.columns.lastIndex
                val curvature = objective.hessian.getValue(continuous to continuous)
                (curvature > Rational.ZERO) shouldBe true
                objective.terms.getValue(continuous) + curvature * Rational.of(1, 3) shouldBe Rational.ZERO
                objective.hessian.keys
                    .filter { it.first != it.second }
                    .isEmpty() shouldBe true
                val values =
                    (0..2).flatMap { x ->
                        (0..2).flatMap { y ->
                            (0..2).map { z ->
                                objective.evaluate(listOf(Rational.of(x), Rational.of(y), Rational.of(z), Rational.of(1, 3)))
                            }
                        }
                    }
                values.minOrNull() shouldBe instance.expectedRealObjective
            }
            for (n in listOf(2, 3, 5)) {
                test("quadratic-catalogue/coupled-lots-exhaustive-$n-seed-$seed") {
                    val instance = QuadraticCatalogue.integerLots(n, seed)
                    val program = QuadraticProgram.of(instance.model)
                    program.isConvex shouldBe true
                    val objective = requireNotNull(program.objective)
                    program.columns.size shouldBe n + 1
                    program.columns.take(n).forEach { column ->
                        column.integer shouldBe true
                        column.lower shouldBe Rational.ZERO
                        column.upper shouldBe Rational.of(3)
                    }
                    val continuous = program.columns.lastIndex
                    val curvature = objective.hessian.getValue(continuous to continuous)
                    (curvature > Rational.ZERO) shouldBe true
                    objective.terms.getValue(continuous) + curvature * Rational.of(1, 3) shouldBe Rational.ZERO
                    objective.hessian.keys.any { it.first != it.second && continuous in listOf(it.first, it.second) } shouldBe false
                    val points =
                        (0 until n)
                            .fold(listOf(emptyList<Rational>())) { prefixes, _ ->
                                prefixes.flatMap { prefix -> (0..3).map { prefix + Rational.of(it) } }
                            }.map { it + Rational.of(1, 3) }
                    val feasible =
                        points.filter { point ->
                            program.rows.all { row ->
                                val activity = row.terms.entries.fold(Rational.ZERO) { sum, (i, c) -> sum + c * point[i] }
                                if (row.relation == LinearRelation.EQUAL) activity == row.rhs else activity <= row.rhs
                            }
                        }
                    feasible.minOf { objective.evaluate(it) } shouldBe instance.expectedRealObjective
                }
            }
            for (family in 0..4) {
                test("quadratic-catalogue/kotlin-direct-family-$family-seed-$seed") {
                    val instance = QuadraticCatalogue.builders(1, seed)[family]()
                    val result = KotlinBackend().createSolver().use { it.solve(instance.model, SolveOptions(timeoutMillis = 10_000)) }
                    result.status shouldBe SolveStatus.OPTIMAL
                    result.realObjectiveValue shouldBe instance.expectedRealObjective
                }
            }
        }
        test("quadratic-catalogue/seeded-families-and-scaling") {
            val small = QuadraticCatalogue.builders(1, 0).map { it() }
            small.map { it.family }.toSet() shouldBe QuadraticCatalogue.SEEDED
            small.zip(QuadraticCatalogue.builders(2, 0).map { it() }).forEach { (a, b) -> (b.size > a.size) shouldBe true }
            small.zip(QuadraticCatalogue.builders(1, 1).map { it() }).forEach { (a, b) ->
                (a.expectedRealObjective != b.expectedRealObjective) shouldBe true
            }
        }
    })
