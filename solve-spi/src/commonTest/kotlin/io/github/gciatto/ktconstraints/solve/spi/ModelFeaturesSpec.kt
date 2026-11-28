package io.github.gciatto.ktconstraints.solve.spi

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.core.bitvector.BitVecLiteral
import io.github.gciatto.ktconstraints.core.bitvector.operation.BitVecComparison
import io.github.gciatto.ktconstraints.core.bitvector.operation.BitVecRelation
import io.github.gciatto.ktconstraints.core.bool.BoolOr
import io.github.gciatto.ktconstraints.core.bool.BoolToInt
import io.github.gciatto.ktconstraints.core.global.counting.AllDifferent
import io.github.gciatto.ktconstraints.core.global.counting.BoolCardinality
import io.github.gciatto.ktconstraints.core.global.counting.CardinalityRelation
import io.github.gciatto.ktconstraints.core.global.extensional.Automaton
import io.github.gciatto.ktconstraints.core.global.extensional.Regular
import io.github.gciatto.ktconstraints.core.global.extensional.Transition
import io.github.gciatto.ktconstraints.core.global.graph.Circuit
import io.github.gciatto.ktconstraints.core.global.graph.Inverse
import io.github.gciatto.ktconstraints.core.global.graph.SubCircuit
import io.github.gciatto.ktconstraints.core.global.scheduling.BinPacking
import io.github.gciatto.ktconstraints.core.global.scheduling.Cumulative
import io.github.gciatto.ktconstraints.core.global.scheduling.NoOverlap2D
import io.github.gciatto.ktconstraints.core.integer.IntLiteral
import io.github.gciatto.ktconstraints.core.integer.IntToReal
import io.github.gciatto.ktconstraints.core.integer.arithmetic.IntMax
import io.github.gciatto.ktconstraints.core.integer.arithmetic.IntMin
import io.github.gciatto.ktconstraints.core.integer.arithmetic.IntProduct
import io.github.gciatto.ktconstraints.core.integer.arithmetic.IntSum
import io.github.gciatto.ktconstraints.core.integer.arithmetic.LinearSum
import io.github.gciatto.ktconstraints.core.integer.relation.IntEquality
import io.github.gciatto.ktconstraints.core.integer.relation.IntLessOrEqual
import io.github.gciatto.ktconstraints.core.real.RealLiteral
import io.github.gciatto.ktconstraints.core.real.arithmetic.RealProduct
import io.github.gciatto.ktconstraints.core.real.relation.RealLessThan
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.SolverCapability
import io.github.gciatto.ktconstraints.solve.spi.feature.GlobalKind
import io.github.gciatto.ktconstraints.solve.spi.feature.ModelFeatures
import io.github.gciatto.ktconstraints.solve.spi.feature.ObjectiveKind
import io.github.gciatto.ktconstraints.solve.spi.feature.ProblemClass
import io.github.gciatto.ktconstraints.solve.spi.ranking.Heuristics
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withTests
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import org.gciatto.kt.math.BigInteger

/** Feature extraction drives ranking, so each flag and the derived problem class are pinned down here. */
class ModelFeaturesSpec :
    FunSpec({
        withTests(
            nameFn = { "model-features/problem-class/${it.first}" },
            listOf<Triple<String, ConstraintModel, ProblemClass>>(
                Triple(
                    "pure-boolean",
                    ConstraintModel.of {
                        val flags = List(3) { boolVar("b$it") }
                        add(BoolCardinality(flags, 1, CardinalityRelation.EXACTLY))
                    },
                    ProblemClass.PURE_BOOLEAN,
                ),
                Triple(
                    "linear-integer",
                    ConstraintModel.of {
                        val x = intVar("x", 0..9)
                        val y = intVar("y", 0..9)
                        add(IntLessOrEqual(IntSum(x, y), IntLiteral(10)))
                        maximize(LinearSum(listOf(x, y), listOf(BigInteger.of(3), BigInteger.TWO)))
                    },
                    ProblemClass.LINEAR_INTEGER,
                ),
                Triple(
                    "nonlinear-integer",
                    ConstraintModel.of {
                        val x = intVar("x", 0..9)
                        val y = intVar("y", 0..9)
                        add(IntEquality(IntProduct(x, y), IntLiteral(12)))
                    },
                    ProblemClass.NONLINEAR_INTEGER,
                ),
                Triple(
                    "globals",
                    ConstraintModel.of {
                        val xs = List(3) { intVar("x$it", 0..2) }
                        add(AllDifferent(xs))
                    },
                    ProblemClass.CP_GLOBALS,
                ),
                Triple(
                    "reified-relations",
                    ConstraintModel.of {
                        val x = intVar("x", 0..9)
                        add(BoolOr(IntEquality(x, IntLiteral(1)), IntEquality(x, IntLiteral(2))))
                    },
                    ProblemClass.CP_GLOBALS,
                ),
                Triple(
                    "reals-with-logic",
                    ConstraintModel.of {
                        val r = realVar("r")
                        add(BoolOr(RealLessThan(RealLiteral(Rational.of(1, 2)), r), RealLessThan(r, RealLiteral(Rational.ZERO))))
                    },
                    ProblemClass.SMT_REAL,
                ),
                Triple(
                    "linear-program",
                    ConstraintModel.of {
                        val r = realVar("r")
                        add(RealLessThan(RealLiteral(Rational.of(1, 2)), r))
                        minimize(r)
                    },
                    ProblemClass.LINEAR_PROGRAM,
                ),
                Triple(
                    "mixed-integer-program",
                    ConstraintModel.of {
                        val r = realVar("r")
                        val n = intVar("n", 0..9)
                        add(r le IntToReal(n) * Rational.of(1, 3))
                        maximize(r)
                    },
                    ProblemClass.MIXED_INTEGER_PROGRAM,
                ),
                Triple(
                    "binary-program",
                    ConstraintModel.of {
                        val xs = List(3) { intVar("x$it", 0..1) }
                        val flag = boolVar("flag")
                        add(
                            IntLessOrEqual(
                                IntSum(LinearSum(xs, listOf(BigInteger.of(2), BigInteger.of(3), BigInteger.of(4))), BoolToInt(flag)),
                                IntLiteral(5),
                            ),
                        )
                        maximize(LinearSum(xs, listOf(BigInteger.ONE, BigInteger.TWO, BigInteger.of(3))))
                    },
                    ProblemClass.BINARY_PROGRAM,
                ),
                Triple(
                    "bit-vectors",
                    ConstraintModel.of {
                        val v = bitVecVar("v", 8)
                        add(BitVecComparison(BitVecRelation.UNSIGNED_LESS_THAN, v, BitVecLiteral(BigInteger.of(3), 8)))
                    },
                    ProblemClass.SMT_BITVECTOR,
                ),
            ),
        ) { (_, model, expected) -> ModelFeatures.of(model).problemClass shouldBe expected }

        test("model-features/flags-sizes-and-magnitudes") {
            val model =
                ConstraintModel.of {
                    val x = intVar("x", -5..9)
                    val y = intVar("y", 0..1_000)
                    val b = boolVar("b")
                    add(BoolOr(b, IntEquality(IntProduct(x, y), IntLiteral(-20_000))))
                    add(AllDifferent(listOf(x, y)))
                    minimize(IntProduct(x, y))
                }
            val features = ModelFeatures.of(model)
            features.usesBooleans shouldBe true
            features.usesIntegers shouldBe true
            features.usesReals shouldBe false
            features.usesBitVectors shouldBe false
            features.nonlinear shouldBe true
            features.reified shouldBe true
            features.globals shouldBe setOf(GlobalKind.ALL_DIFFERENT)
            features.objective shouldBe ObjectiveKind.NONLINEAR
            features.variables shouldBe 3
            features.constraints shouldBe 2
            features.maxMagnitude shouldBe BigInteger.of(20_000)
        }

        test("model-features/quadratic-real-objectives-need-their-own-capability") {
            val quadratic =
                ConstraintModel.of {
                    val x = intVar("x", 0..3)
                    val y = intVar("y", 0..3)
                    val r = realVar("r")
                    maximize(IntToReal(IntProduct(x, y)) + r)
                    add(r le 1)
                }
            val features = ModelFeatures.of(quadratic)
            features.realObjective shouldBe true
            features.objective shouldBe ObjectiveKind.NONLINEAR
            Heuristics.requiredCapabilities(features) shouldContain SolverCapability.NONLINEAR_REAL_OBJECTIVES
            val integerProduct =
                ConstraintModel.of {
                    val x = intVar("x", 0..3)
                    maximize(IntProduct(x, x))
                }
            Heuristics.requiredCapabilities(ModelFeatures.of(integerProduct)) shouldNotContain SolverCapability.NONLINEAR_REAL_OBJECTIVES
        }

        test("model-features/real-products-of-variables-are-nonlinear") {
            val model =
                ConstraintModel.of {
                    val x = realVar("x")
                    val y = realVar("y")
                    minimize(RealProduct(x, y) + RealProduct(x, RealLiteral(Rational.of(2))))
                }
            val features = ModelFeatures.of(model)
            features.nonlinear shouldBe true
            features.objective shouldBe ObjectiveKind.NONLINEAR
            Heuristics.requiredCapabilities(features) shouldContain SolverCapability.NONLINEAR_REAL_OBJECTIVES
            val scaled =
                ConstraintModel.of {
                    val x = realVar("x")
                    minimize(RealProduct(x, RealLiteral(Rational.of(2))))
                }
            ModelFeatures.of(scaled).nonlinear shouldBe false
        }

        test("model-features/min-and-max-are-globals") {
            val model =
                ConstraintModel.of {
                    val x = intVar("x", 0..3)
                    val y = intVar("y", 0..3)
                    add(IntLessOrEqual(IntMax(listOf(x, y)), IntMin(listOf(x, IntLiteral(2)))))
                }
            val features = ModelFeatures.of(model)
            features.globals shouldBe setOf(GlobalKind.MIN_MAX)
            features.problemClass shouldBe ProblemClass.CP_GLOBALS
        }

        test("model-features/structural-globals-and-bool-to-int") {
            val model =
                ConstraintModel.of {
                    val xs = List(3) { intVar("x$it", 0..2) }
                    add(Inverse(xs, xs))
                    add(Circuit(xs))
                    add(Cumulative(xs, List(3) { BigInteger.ONE }, List(3) { BigInteger.ONE }, BigInteger.TWO))
                    add(IntLessOrEqual(BoolToInt(IntEquality(xs[0], IntLiteral(1))), xs[1]))
                }
            val features = ModelFeatures.of(model)
            features.globals shouldBe setOf(GlobalKind.INVERSE, GlobalKind.CIRCUIT, GlobalKind.CUMULATIVE)
            features.reified shouldBe true
        }

        test("model-features/routing-and-packing-globals") {
            val model =
                ConstraintModel.of {
                    val xs = List(2) { intVar("x$it", 0..1) }
                    val one = listOf(BigInteger.ONE, BigInteger.ONE)
                    add(Regular(xs, Automaton(0, setOf(0), listOf(Transition(0, BigInteger.ZERO, 0)))))
                    add(SubCircuit(xs))
                    add(BinPacking(xs, one, xs))
                    add(NoOverlap2D(xs, xs, one, one))
                }
            ModelFeatures.of(model).globals shouldBe
                setOf(GlobalKind.REGULAR, GlobalKind.SUBCIRCUIT, GlobalKind.BIN_PACKING, GlobalKind.NO_OVERLAP_2D)
        }

        test("model-features/satisfaction-has-no-objective") {
            ModelFeatures.of(ConstraintModel.of { intVar("x", 0..1) }).objective shouldBe ObjectiveKind.NONE
        }
    })
