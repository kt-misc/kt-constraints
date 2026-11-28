@file:OptIn(ExperimentalWasmJsInterop::class)

package io.github.gciatto.ktconstraints.js

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.core.evaluation.GroundEvaluator
import io.github.gciatto.ktconstraints.core.integer.IntLiteral
import io.github.gciatto.ktconstraints.core.real.RealLiteral
import io.github.gciatto.ktconstraints.js.expression.BoolExpression
import io.github.gciatto.ktconstraints.js.expression.IntExpression
import io.github.gciatto.ktconstraints.js.expression.RealExpression
import io.github.gciatto.ktconstraints.js.expression.constant
import io.github.gciatto.ktconstraints.js.expression.int
import io.github.gciatto.ktconstraints.js.expression.rational
import io.github.gciatto.ktconstraints.js.expression.real
import io.github.gciatto.ktconstraints.js.solve.Solver
import io.github.gciatto.ktconstraints.solve.kotlin.KotlinBackend
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withTests
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.await
import org.gciatto.kt.math.BigInteger
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsBigInt
import kotlin.js.Promise
import kotlin.js.jsTypeOf

/** Exercises exported JavaScript method names and values with a test-only backend dependency. */
class KotlinFacadeSpec :
    FunSpec({
        fun integer(value: Any) = (value as IntExpression).expr

        fun rationalValue(value: Any) = (value as RealExpression).expr

        withTests(
            nameFn = { "literals/int/${it.first}" },
            listOf<Pair<Any, Long>>(7.0 to 7, -3.0 to -3, "42" to 42, "-5" to -5, jsInteger("9") to 9),
        ) { (value, expected) ->
            integer(int(value)) shouldBe IntLiteral(expected)
            integer(constant(value)) shouldBe IntLiteral(expected)
        }

        withTests(
            nameFn = { "literals/real/${it.first}" },
            listOf<Pair<Any, Rational>>(
                0.1 to Rational.of(1, 10),
                4.5 to Rational.of(9, 2),
                1e-7 to Rational.of(1, 10_000_000),
                3.0 to Rational.of(3),
                "4.5" to Rational.of(9, 2),
                "-2/6" to Rational.of(-1, 3),
                "7" to Rational.of(7),
                jsInteger("5") to Rational.of(5),
            ),
        ) { (value, expected) ->
            rationalValue(real(value)) shouldBe RealLiteral(expected)
            rationalValue(rational(value)) shouldBe RealLiteral(expected)
        }

        test("literals/constant-picks-the-sort-from-the-value") {
            rationalValue(constant(0.5)) shouldBe RealLiteral(Rational.of(1, 2))
            rationalValue(constant("2.5")) shouldBe RealLiteral(Rational.of(5, 2))
            rationalValue(constant("1/3")) shouldBe RealLiteral(Rational.of(1, 3))
            rationalValue(constant(4.0, 2.0)) shouldBe RealLiteral(Rational.of(2))
            integer(constant("123456789012345678901234567890")) shouldBe IntLiteral(BigInteger.of("123456789012345678901234567890"))
        }

        test("literals/rational-divides-exactly") {
            rationalValue(rational(1.0, 3.0)) shouldBe RealLiteral(Rational.of(1, 3))
            rationalValue(rational("1.5", 0.5)) shouldBe RealLiteral(Rational.of(3))
            rationalValue(rational(jsInteger("2"), "4")) shouldBe RealLiteral(Rational.of(1, 2))
        }

        test("literals/inexact-or-invalid-values-are-rejected") {
            shouldThrow<IllegalArgumentException> { int(1.5) }
            shouldThrow<IllegalArgumentException> { int(9007199254740992.0) }
            shouldThrow<IllegalArgumentException> { int("1.5") }
            shouldThrow<IllegalArgumentException> { constant(9007199254740992.0) }
            shouldThrow<IllegalArgumentException> { real(Double.NaN) }
            shouldThrow<IllegalArgumentException> { real(Double.POSITIVE_INFINITY) }
            shouldThrow<IllegalArgumentException> { real("1e3") }
            shouldThrow<IllegalArgumentException> { rational(1.0, 0.0) }
            shouldThrow<IllegalArgumentException> { real(true) }
        }

        test("expressions/quadratic-products-are-exact") {
            val builder = ModelBuilder()
            val x = builder.realVar("x")
            val y = builder.realVar("y")
            x.times(y).expr.variables shouldBe (x.expr.variables + y.expr.variables)
            x.square().expr shouldBe x.times(x).expr
            val a = real("-1/3")
            val b = real("2/5")
            GroundEvaluator.evaluate(a.times(b).expr) shouldBe Rational.of(-2, 15)
            GroundEvaluator.evaluate(a.square().expr) shouldBe Rational.of(1, 9)
            GroundEvaluator.evaluate(int(3).square().expr) shouldBe BigInteger.of(9)
            GroundEvaluator.evaluate(int(3).toReal().times(b).expr) shouldBe Rational.of(6, 5)
            GroundEvaluator.evaluate(b.times(int(3).toReal()).expr) shouldBe Rational.of(6, 5)
            GroundEvaluator.evaluate(
                a
                    .times(b)
                    .plus(a.square())
                    .scale(-3)
                    .expr,
            ) shouldBe Rational.of(1, 15)
        }

        test("portable facade resolves a JavaScript Promise with an exact bigint") {
            val solver = Solver(KotlinBackend().createSolver()).asDynamic()
            try {
                val builder = ModelBuilder().asDynamic()
                val x = builder.intVar("x", jsInteger("1180591620717411303424"), jsInteger("1180591620717411303426"))
                builder.add(x.eq(constant(jsInteger("1180591620717411303425"))))
                val pending = solver.solve(builder.build(), null, null, null)
                jsTypeOf(pending.then) shouldBe "function"
                val outcome = awaited(pending)
                outcome.status as String shouldBe "FEASIBLE"
                outcome.route as String shouldBe "kotlin/direct"
                val value = outcome.solution.intValueOf(x)
                jsTypeOf(value) shouldBe "bigint"
                value.toString() shouldBe "1180591620717411303425"
            } finally {
                solver.close()
            }
        }

        test("portable facade returns exact rational strings") {
            val solver = Solver(KotlinBackend().createSolver()).asDynamic()
            try {
                val builder = ModelBuilder().asDynamic()
                val r = builder.realVar("r")
                builder.add(r.eq(real("1/3")))
                val outcome = awaited(solver.solve(builder.build(), null, null, null))
                outcome.status as String shouldBe "FEASIBLE"
                outcome.solution.realValueOf(r) as String shouldBe "1/3"
            } finally {
                solver.close()
            }
        }

        test("portable facade implements the JavaScript async iterator protocol") {
            val solver = Solver(KotlinBackend().createSolver()).asDynamic()
            try {
                val builder = ModelBuilder().asDynamic()
                val x = builder.intVar("x", jsInteger("0"), jsInteger("2"))
                val iterable = solver.solutions(builder.build(), null, null)
                val iterator = iterable[js("Symbol.asyncIterator")]()
                val answers = mutableListOf<String>()
                var completions = 0
                repeat(4) {
                    val item = awaited(iterator.next())
                    item.done as Boolean shouldBe false
                    val event = item.value
                    if (event.solution != null) {
                        answers += event.solution.intValueOf(x).toString()
                    } else {
                        event.outcome.status as String shouldBe "FEASIBLE"
                        event.outcome.termination as String shouldBe "COMPLETED"
                        completions++
                    }
                }
                answers.sorted() shouldBe listOf("0", "1", "2")
                completions shouldBe 1
                awaited(iterator.next()).done as Boolean shouldBe true
            } finally {
                solver.close()
            }
        }

        test("returning from a JavaScript async iterator releases only that search") {
            val solver = Solver(KotlinBackend().createSolver()).asDynamic()
            try {
                val builder = ModelBuilder().asDynamic()
                builder.intVar("x", jsInteger("0"), jsInteger("5"))
                val model = builder.build()
                val iterable = solver.solutions(model, null, null)
                val iterator = iterable[js("Symbol.asyncIterator")]()
                awaited(iterator.next()).done as Boolean shouldBe false
                awaited(iterator["return"]()).done as Boolean shouldBe true
                awaited(solver.solve(model, null, null, null)).status as String shouldBe "FEASIBLE"
            } finally {
                solver.close()
            }
        }

        test("portable facade preserves session frames assumption identity and close") {
            val solver = Solver(KotlinBackend().createSolver()).asDynamic()
            try {
                val builder = ModelBuilder().asDynamic()
                val x = builder.intVar("x", jsInteger("0"), jsInteger("2"))
                val session = solver.openSession(builder.build())
                try {
                    session.add(x.ge(constant(jsInteger("1"))))
                    val frame = session.push()
                    session.add(x.lt(constant(jsInteger("1"))))
                    awaited(session.check(emptyArray<BoolExpression>(), null, null)).status as String shouldBe "UNSATISFIABLE"
                    session.popTo(frame)
                    shouldThrow<IllegalArgumentException> { session.popTo(frame) }

                    val one = x.eq(constant(jsInteger("1"))).unsafeCast<BoolExpression>()
                    val two = x.eq(constant(jsInteger("2"))).unsafeCast<BoolExpression>()
                    val conflict = awaited(session.check(arrayOf(one, two), null, null))
                    conflict.status as String shouldBe "UNSATISFIABLE"
                    conflict.unsatCore.length as Int shouldBe 2
                    (conflict.unsatCore[0] === one) shouldBe true
                    (conflict.unsatCore[1] === two) shouldBe true

                    val restored = awaited(session.check(arrayOf(two), null, null))
                    restored.status as String shouldBe "SATISFIABLE"
                    restored.solution.intValueOf(x).toString() shouldBe "2"
                    awaited(session.check(emptyArray<BoolExpression>(), null, null)).status as String shouldBe "SATISFIABLE"
                    solver.close()
                    shouldThrow<IllegalStateException> { session.push() }
                } finally {
                    session.close()
                    session.close()
                }
            } finally {
                solver.close()
            }
        }

        test("an already aborted JavaScript signal rejects the Promise without timers") {
            val solver = Solver(KotlinBackend().createSolver()).asDynamic()
            try {
                val controller = js("new AbortController()")
                controller.abort()
                val model = ModelBuilder().build()
                rejected(solver.solve(model, null, null, controller.signal)) shouldBe true
                awaited(solver.solve(model, null, null, null)).status as String shouldBe "FEASIBLE"
            } finally {
                solver.close()
            }
        }
    })

private fun jsInteger(value: String): JsBigInt = js("BigInt")(value).unsafeCast<JsBigInt>()

private suspend fun awaited(value: Promise<dynamic>): dynamic = value.await()

private suspend fun rejected(value: dynamic): Boolean = awaited(value.then(js("() => false"), js("() => true"))) as Boolean
