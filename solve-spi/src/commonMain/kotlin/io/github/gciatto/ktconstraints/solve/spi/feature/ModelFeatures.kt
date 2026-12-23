package io.github.gciatto.ktconstraints.solve.spi.feature
import io.github.gciatto.ktconstraints.core.Expr
import io.github.gciatto.ktconstraints.core.Sort
import io.github.gciatto.ktconstraints.core.bitvector.BitVecVar
import io.github.gciatto.ktconstraints.core.bool.BoolAnd
import io.github.gciatto.ktconstraints.core.bool.BoolEquality
import io.github.gciatto.ktconstraints.core.bool.BoolExpr
import io.github.gciatto.ktconstraints.core.bool.BoolImplies
import io.github.gciatto.ktconstraints.core.bool.BoolLiteral
import io.github.gciatto.ktconstraints.core.bool.BoolNot
import io.github.gciatto.ktconstraints.core.bool.BoolOr
import io.github.gciatto.ktconstraints.core.bool.BoolToInt
import io.github.gciatto.ktconstraints.core.bool.BoolVar
import io.github.gciatto.ktconstraints.core.evaluation.fold
import io.github.gciatto.ktconstraints.core.global.counting.AllDifferent
import io.github.gciatto.ktconstraints.core.global.counting.BoolCardinality
import io.github.gciatto.ktconstraints.core.global.extensional.Element
import io.github.gciatto.ktconstraints.core.global.extensional.Regular
import io.github.gciatto.ktconstraints.core.global.extensional.Table
import io.github.gciatto.ktconstraints.core.global.graph.Circuit
import io.github.gciatto.ktconstraints.core.global.graph.Inverse
import io.github.gciatto.ktconstraints.core.global.graph.SubCircuit
import io.github.gciatto.ktconstraints.core.global.scheduling.BinPacking
import io.github.gciatto.ktconstraints.core.global.scheduling.Cumulative
import io.github.gciatto.ktconstraints.core.global.scheduling.NoOverlap2D
import io.github.gciatto.ktconstraints.core.integer.IntLiteral
import io.github.gciatto.ktconstraints.core.integer.IntVar
import io.github.gciatto.ktconstraints.core.integer.arithmetic.IntMax
import io.github.gciatto.ktconstraints.core.integer.arithmetic.IntMin
import io.github.gciatto.ktconstraints.core.integer.arithmetic.IntProduct
import io.github.gciatto.ktconstraints.core.integer.arithmetic.LinearSum
import io.github.gciatto.ktconstraints.core.real.RealVar
import io.github.gciatto.ktconstraints.core.real.arithmetic.RealProduct
import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.spi.algebra.Convexity
import io.github.gciatto.ktconstraints.solve.spi.algebra.PolynomialNormalizer
import org.gciatto.kt.math.BigInteger

/** What a model uses, computed in one walk; the input of ranking heuristics and of benchmark evidence lookups. */
class ModelFeatures private constructor(
    /** Whether Boolean variables or expressions occur. */
    val usesBooleans: Boolean,
    /** Whether integer variables or expressions occur. */
    val usesIntegers: Boolean,
    /** Whether exact reals occur. */
    val usesReals: Boolean,
    /** Whether bit-vectors occur. */
    val usesBitVectors: Boolean,
    /** Whether a product multiplies two variable factors in a constraint, or the objective is not linear once expanded. */
    val nonlinear: Boolean,
    /** Whether a relation or global sits under a Boolean connective other than top-level conjunction. */
    val reified: Boolean,
    /** Global constraints used. */
    val globals: Set<GlobalKind>,
    /** Objective shape. */
    val objective: ObjectiveKind,
    /** Declared variables. */
    val variables: Int,
    /** Top-level constraints. */
    val constraints: Int,
    /** Expression nodes across constraints and objective. */
    val nodes: Int,
    /** Largest absolute integer among literals, coefficients and domain bounds. */
    val maxMagnitude: BigInteger,
    /** Whether a Boolean connective (or, not, implication, equivalence, nested and) occurs below top-level conjunction. */
    val logic: Boolean,
    /** Whether every integer variable ranges over `0..1`, making integer columns binary. */
    val binaryIntegers: Boolean,
    /** Whether the objective is real rather than integer. */
    val realObjective: Boolean,
    /**
     * Whether optimizing the objective is a convex problem over the whole space, decided exactly: true without an
     * objective or with a linear one, false for objectives that are no polynomial of degree at most two.
     */
    val convexObjective: Boolean,
    private val nonlinearConstraints: Boolean,
) {
    /**
     * Whether the model is a linear program in the broad sense: a conjunction of linear relations over integers, reals
     * and Booleans, without logic, globals or products of variables, so simplex-based techniques apply directly.
     */
    val linear: Boolean get() = !logic && !reified && globals.isEmpty() && !nonlinear && !usesBitVectors

    /** Whether every constraint is linear and the objective quadratic. */
    private val quadraticProgram: Boolean
        get() = objective == ObjectiveKind.QUADRATIC && !logic && !reified && globals.isEmpty() && !nonlinearConstraints

    /** The family heuristics and benchmark evidence key on; the most specialised sort wins. */
    val problemClass: ProblemClass
        get() =
            when {
                usesBitVectors -> ProblemClass.SMT_BITVECTOR
                usesReals && quadraticProgram ->
                    if (usesIntegers) ProblemClass.MIXED_INTEGER_QUADRATIC_PROGRAM else ProblemClass.QUADRATIC_PROGRAM
                usesReals && linear -> if (usesIntegers) ProblemClass.MIXED_INTEGER_PROGRAM else ProblemClass.LINEAR_PROGRAM
                usesReals -> ProblemClass.SMT_REAL
                !usesIntegers -> ProblemClass.PURE_BOOLEAN
                globals.isNotEmpty() || reified -> ProblemClass.CP_GLOBALS
                quadraticProgram && binaryIntegers -> ProblemClass.BINARY_QUADRATIC_PROGRAM
                nonlinear || objective == ObjectiveKind.NONLINEAR -> ProblemClass.NONLINEAR_INTEGER
                linear && binaryIntegers -> ProblemClass.BINARY_PROGRAM
                else -> ProblemClass.LINEAR_INTEGER
            }

    /** Feature walk. */
    companion object {
        private val CONVEX = setOf(Convexity.STRICTLY_CONVEX, Convexity.CONVEX)
        private val CONCAVE = setOf(Convexity.STRICTLY_CONCAVE, Convexity.CONCAVE)

        /** Extracts the features of [model]. */
        fun of(model: ConstraintModel): ModelFeatures {
            val walk = Walk()
            model.variables.forEach { walk.variable(it.sort, it) }
            model.constraints.forEach { walk.constraint(it) }
            val nonlinearConstraints = walk.nonlinear
            val index = model.variables.withIndex().associate { (i, v) -> v.id to i }
            val polynomial = model.objective?.let { PolynomialNormalizer({ index[it] }).polynomial(it.expression) }
            val structural = model.objective?.let { walk.objective(it.expression) } ?: ObjectiveKind.NONE
            val objective =
                when {
                    structural == ObjectiveKind.NONE -> ObjectiveKind.NONE
                    polynomial == null -> structural
                    polynomial.isAffine -> ObjectiveKind.LINEAR
                    else -> ObjectiveKind.QUADRATIC
                }
            val convexObjective =
                when (objective) {
                    ObjectiveKind.NONE, ObjectiveKind.LINEAR -> true
                    ObjectiveKind.NONLINEAR -> false
                    ObjectiveKind.QUADRATIC -> {
                        val shape = Convexity.of(requireNotNull(polynomial).hessian, model.variables.size)
                        val maximize = requireNotNull(model.objective).maximize
                        shape == Convexity.LINEAR ||
                            if (maximize) shape in CONCAVE else shape in CONVEX
                    }
                }
            return ModelFeatures(
                usesBooleans = walk.booleans,
                usesIntegers = walk.integers,
                usesReals = walk.reals,
                usesBitVectors = walk.bitVectors,
                nonlinear = nonlinearConstraints || objective == ObjectiveKind.QUADRATIC || objective == ObjectiveKind.NONLINEAR,
                reified = walk.reified,
                globals = walk.globals.sortedBy { it.ordinal }.toSet(),
                objective = objective,
                variables = model.variables.size,
                constraints = model.constraints.size,
                nodes = walk.nodes,
                maxMagnitude = walk.magnitude,
                logic = walk.logic,
                binaryIntegers = walk.binary,
                realObjective = model.objective?.expression?.sort == Sort.Real,
                convexObjective = convexObjective,
                nonlinearConstraints = nonlinearConstraints,
            )
        }
    }

    /** Accumulates flags over every visited node. */
    private class Walk {
        var booleans = false
        var integers = false
        var reals = false
        var bitVectors = false
        var nonlinear = false
        var reified = false
        var logic = false
        var binary = true
        val globals = mutableSetOf<GlobalKind>()
        var nodes = 0
        var magnitude: BigInteger = BigInteger.ZERO

        fun variable(
            sort: Sort,
            variable: Any,
        ) {
            when (sort) {
                Sort.Bool -> booleans = true
                Sort.Integer -> integers = true
                Sort.Real -> reals = true
                is Sort.BitVector -> bitVectors = true
            }
            if (variable is IntVar) {
                variable.domain.intervals.forEach {
                    record(it.min)
                    record(it.max)
                }
                if (variable.domain.intervals.any { it.min < BigInteger.ZERO || it.max > BigInteger.ONE }) binary = false
            }
        }

        /** Walks [constraint], descending through top-level conjunctions without counting them as reification. */
        fun constraint(constraint: BoolExpr) {
            val spine = ArrayDeque(listOf(constraint))
            while (spine.isNotEmpty()) {
                val node = spine.removeLast()
                if (node is BoolAnd) {
                    nodes++
                    spine += node.right
                    spine += node.left
                } else {
                    visit(node)
                }
            }
        }

        fun objective(expression: Expr): ObjectiveKind {
            val before = nonlinear
            nonlinear = false
            visit(expression)
            val kind = if (nonlinear) ObjectiveKind.NONLINEAR else ObjectiveKind.LINEAR
            nonlinear = before || nonlinear
            return kind
        }

        /** One fold per expression; each node reports whether it contains a variable and whether it is a relation. */
        private fun visit(expression: Expr) {
            expression.fold { node, children: List<NodeFacts> ->
                nodes++
                note(node, children)
                NodeFacts(
                    variable = node is BoolVar || node is IntVar || node is RealVar || node is BitVecVar || children.any { it.variable },
                    relation = isRelation(node) || children.any { it.relation },
                )
            }
        }

        private fun note(
            node: Expr,
            children: List<NodeFacts>,
        ) {
            when (node.sort) {
                Sort.Bool -> booleans = true
                Sort.Integer -> integers = true
                Sort.Real -> reals = true
                is Sort.BitVector -> bitVectors = true
            }
            when (node) {
                is IntProduct, is RealProduct -> if (children.all { it.variable }) nonlinear = true
                is IntLiteral -> record(node.value)
                is LinearSum -> (node.coefficients + node.constant).forEach { record(it) }
                is AllDifferent -> globals += GlobalKind.ALL_DIFFERENT
                is Table -> globals += GlobalKind.TABLE
                is Element -> globals += GlobalKind.ELEMENT
                is BoolCardinality -> globals += GlobalKind.CARDINALITY
                is IntMin, is IntMax -> globals += GlobalKind.MIN_MAX
                is Inverse -> globals += GlobalKind.INVERSE
                is Circuit -> globals += GlobalKind.CIRCUIT
                is Cumulative -> globals += GlobalKind.CUMULATIVE
                is Regular -> globals += GlobalKind.REGULAR
                is SubCircuit -> globals += GlobalKind.SUBCIRCUIT
                is BinPacking -> globals += GlobalKind.BIN_PACKING
                is NoOverlap2D -> globals += GlobalKind.NO_OVERLAP_2D
                else -> Unit
            }
            if (node.isConnective() && children.any { it.relation }) reified = true
            if (node is BoolOr || node is BoolNot || node is BoolImplies || node is BoolEquality || node is BoolAnd) logic = true
        }

        private fun record(value: BigInteger) {
            magnitude = magnitude.max(value.absoluteValue)
        }
    }
}

/** Whether a node is a Boolean connective, whose relation operands would need reification. */
private fun Expr.isConnective(): Boolean =
    this is BoolOr ||
        this is BoolNot ||
        this is BoolToInt ||
        this is BoolImplies ||
        this is BoolEquality ||
        this is BoolCardinality ||
        this is BoolAnd

/** Whether a Boolean node is a relation or global rather than a variable, literal or connective. */
private fun isRelation(node: Expr): Boolean = node is BoolExpr && node !is BoolVar && node !is BoolLiteral && !node.isConnective()
