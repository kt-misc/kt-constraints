package io.github.gciatto.ktconstraints.solve.kotlin.lp

import io.github.gciatto.ktconstraints.core.Rational
import io.github.gciatto.ktconstraints.solve.linear.LinearProgram
import io.github.gciatto.ktconstraints.solve.linear.LinearRelation
import io.github.gciatto.ktconstraints.solve.linear.LinearRow

/**
 * Exact bounded-variable simplex over a [LinearProgram]'s continuous relaxation (integrality is ignored). Columns are
 * variables `0 until n`; row `r` gets the slack variable `n + r`, equal to its left-hand side and bounded by its
 * right-hand side. Values are [DeltaRational]s, so strict rows hold exactly. [check] is the general simplex of
 * Dutertre and de Moura, [maximize] the primal simplex with bound flips. [check] uses Bland's rule; [maximize] uses Dantzig's rule and falls
 * back to Bland's after a run of degenerate steps, so neither cycles.
 * Bounds can be tightened between calls, which is how branch and bound reuses one tableau. Failures and optima leave
 * [conflict], [ray] or [duals] behind, for [Certificates] to check against the original constraints.
 */
internal class Simplex(
    /** Number of columns; variables `0 until columns`. */
    private val columns: Int,
    rowTerms: List<Map<Int, Rational>>,
    /** Polled before every pivot: true stops the search with [SimplexStopped]. */
    private val stopped: () -> Boolean = { false },
) {
    private val rowTerms = rowTerms.toMutableList()
    private val size get() = columns + rowTerms.size
    private val lower = MutableList<DeltaRational?>(columns + rowTerms.size) { null }
    private val upper = MutableList<DeltaRational?>(columns + rowTerms.size) { null }
    private val value = MutableList(columns + rowTerms.size) { DeltaRational.ZERO }

    /** The tableau: each basic variable as a combination of nonbasic ones. */
    private val rows = HashMap<Int, MutableMap<Int, Rational>>()

    /** Pivots performed so far, for statistics. */
    var pivots = 0L
        private set

    /** After [check] fails: bounds whose combination is contradictory, with positive Farkas multipliers. */
    var conflict: List<Use> = emptyList()
        private set

    /** After [maximize] fails: an improving direction per column (absent means 0) that no bound or row limits. */
    var ray: Map<Int, Rational> = emptyMap()
        private set

    /** After [maximize] succeeds: bounds whose combination yields `objective ≤ optimum`, with dual multipliers. */
    var duals: List<Use> = emptyList()
        private set

    init {
        this.rowTerms.forEachIndexed { r, terms -> rows[columns + r] = terms.toMutableMap() }
    }

    /**
     * The continuous relaxation of [program] plus [extra] rows, such as cuts; row `r` of `program.rows + extra` is
     * bounded through slack `columns + r`.
     */
    constructor(program: LinearProgram, extra: List<LinearRow> = emptyList(), stopped: () -> Boolean = { false }) :
        this(program.columns.size, (program.rows + extra).map { it.terms }, stopped) {
        program.columns.forEachIndexed { i, column ->
            bound(i, column.lower?.let { DeltaRational.of(it) }, column.upper?.let { DeltaRational.of(it) })
        }
        (program.rows + extra).forEachIndexed { r, row ->
            val rhs = DeltaRational.of(row.rhs)
            when (row.relation) {
                LinearRelation.LESS_OR_EQUAL -> bound(columns + r, null, rhs)
                LinearRelation.LESS -> bound(columns + r, null, rhs - DeltaRational(Rational.ZERO, Rational.ONE))
                LinearRelation.EQUAL -> bound(columns + r, rhs, rhs)
            }
        }
    }

    /**
     * Appends [extra] rows, such as cuts, to the current tableau: each new slack starts basic, expressed through the
     * current nonbasic variables, so the next [check] repairs the basis instead of solving again from scratch.
     */
    fun addRows(extra: List<LinearRow>) {
        for (row in extra) {
            val slack = size
            rowTerms += row.terms
            val expressed = HashMap<Int, Rational>()
            row.terms.forEach { (j, c) -> rows[j]?.forEach { (k, a) -> expressed.add(k, c * a) } ?: expressed.add(j, c) }
            rows[slack] = expressed
            value += evaluate(expressed)
            val rhs = DeltaRational.of(row.rhs)
            lower += if (row.relation == LinearRelation.EQUAL) rhs else null
            upper += if (row.relation == LinearRelation.LESS) rhs - DeltaRational(Rational.ZERO, Rational.ONE) else rhs
        }
    }

    /**
     * Pivots the tableau into [guess]'s basis and puts the nonbasic variables at the bounds it names, without regard
     * for feasibility: [check] and [maximize] then repair and finish exactly, usually with few pivots. Variables the
     * guess makes basic but the tableau cannot reach stay nonbasic.
     */
    fun warmStart(guess: FloatingSimplex.Basis) {
        for (entering in guess.basic) {
            if (entering in rows || entering >= size) continue
            val leaving = rows.entries.firstOrNull { (basic, row) -> basic !in guess.basic && entering in row }?.key ?: continue
            pivot(leaving, entering)
        }
        for (k in 0 until size) {
            if (k in rows) continue
            value[k] = if (k in guess.atUpper) upper[k] ?: clamp(k, DeltaRational.ZERO) else lower[k] ?: clamp(k, DeltaRational.ZERO)
        }
        rows.forEach { (basic, row) -> value[basic] = evaluate(row) }
    }

    /** The basic variables, in increasing order. */
    fun basics(): List<Int> = rows.keys.sorted()

    /** Basic [index] as a combination of nonbasic variables, or null when [index] is nonbasic. */
    fun rowOf(index: Int): Map<Int, Rational>? = rows[index]

    /** Column [index] as a combination of columns, or slack `columns + r`'s row. */
    fun formOf(index: Int): Map<Int, Rational> = if (index < columns) mapOf(index to Rational.ONE) else rowTerms[index - columns]

    /** The current value of column [index]. */
    fun valueOf(index: Int): DeltaRational = value[index]

    /** Lower bound of column [index], or null. */
    fun lowerOf(index: Int): DeltaRational? = lower[index]

    /** Upper bound of column [index], or null. */
    fun upperOf(index: Int): DeltaRational? = upper[index]

    /** Tightens column [index]'s bounds; [check] restores feasibility, or proves there is none. */
    fun bound(
        index: Int,
        lower: DeltaRational?,
        upper: DeltaRational?,
    ) {
        this.lower[index] = lower
        this.upper[index] = upper
        if (index !in rows) update(index, clamp(index, value[index]))
    }

    /** Pivots until every bound holds; false when the bounds and rows are infeasible. */
    suspend fun check(): Boolean {
        val checkpoint = SearchCheckpoint(stopped)
        (0 until size).firstOrNull { i -> lower[i]?.let { low -> upper[i]?.let { low > it } } == true }?.let {
            conflict = listOf(Use(it, true, Rational.ONE), Use(it, false, Rational.ONE))
            return false
        }
        while (true) {
            checkpoint.poll()
            var violated = -1
            for (basic in rows.keys) if ((violated < 0 || basic < violated) && violates(basic)) violated = basic
            if (violated < 0) return true
            val row = rows.getValue(violated)
            val raise = lower[violated]?.let { value[violated] < it } == true
            val entering =
                row.entries
                    .filter { (j, a) -> if (raise == a > Rational.ZERO) canIncrease(j) else canDecrease(j) }
                    .minOfOrNull { it.key }
            if (entering == null) {
                conflict = explain(violated, row, raise)
                return false
            }
            pivotAndUpdate(violated, entering, requireNotNull(if (raise) lower[violated] else upper[violated]))
        }
    }

    /**
     * Maximizes `Σ objective[j]·x[j]` from a feasible state ([check] must have succeeded): returns false when the
     * objective is unbounded, true when the current state is optimal.
     */
    suspend fun maximize(objective: Map<Int, Rational>): Boolean {
        val checkpoint = SearchCheckpoint(stopped)
        var degenerate = 0
        while (true) {
            checkpoint.poll()
            val costs = reducedCosts(objective)
            val eligible = costs.entries.filter { (j, c) -> if (c > Rational.ZERO) canIncrease(j) else canDecrease(j) }
            // Dantzig's rule (largest cost) moves fastest; after a run of degenerate steps, Bland's rule rules out cycling.
            val entering =
                if (degenerate < DEGENERATE_STREAK) {
                    eligible.maxWithOrNull(compareBy<Map.Entry<Int, Rational>> { abs(it.value) }.thenByDescending { it.key })?.key
                } else {
                    eligible.minOfOrNull { it.key }
                }
            if (entering == null) {
                duals = costs.map { (k, c) -> if (c > Rational.ZERO) Use(k, true, c) else Use(k, false, -c) }
                return true
            }
            val increase = costs.getValue(entering) > Rational.ZERO
            val step = step(entering, increase)
            if (step == null) {
                ray = direction(entering, if (increase) Rational.ONE else Rational.of(-1))
                return false
            }
            degenerate = if (step.amount == DeltaRational.ZERO) degenerate + 1 else 0
            when (val leaving = step.leaving) {
                null -> update(entering, value[entering] + if (increase) step.amount else DeltaRational.ZERO - step.amount)
                else -> pivotAndUpdate(leaving, entering, requireNotNull(step.target))
            }
        }
    }

    /** The objective's value in the current state. */
    fun objectiveValue(objective: Map<Int, Rational>): DeltaRational =
        objective.entries.fold(DeltaRational.ZERO) { total, (j, c) -> total + value[j] * c }

    /**
     * A positive rational small enough for δ that every bound of the current state still holds, so that
     * `value.at(epsilon)` is an exact solution of the original strict rows.
     */
    fun epsilon(): Rational {
        var epsilon = Rational.ONE
        for (i in 0 until size) {
            lower[i]?.let { epsilon = tighten(epsilon, it, value[i]) }
            upper[i]?.let { epsilon = tighten(epsilon, value[i], it) }
        }
        return epsilon
    }

    /**
     * Why basic [violated] cannot be repaired: every variable of its [row] sits at the bound that blocks it, so the
     * row's identity combined with those bounds and the violated one is contradictory.
     */
    private fun explain(
        violated: Int,
        row: Map<Int, Rational>,
        raise: Boolean,
    ): List<Use> =
        listOf(Use(violated, !raise, Rational.ONE)) +
            row.map { (j, a) -> Use(j, (a > Rational.ZERO) == raise, abs(a)) }

    /** How each column moves when nonbasic [entering] moves by [sign]. */
    private fun direction(
        entering: Int,
        sign: Rational,
    ): Map<Int, Rational> {
        val moves = HashMap<Int, Rational>()
        if (entering < columns) moves[entering] = sign
        rows.forEach { (basic, row) -> if (basic < columns) row[entering]?.let { moves[basic] = it * sign } }
        return moves
    }

    /** The largest movement of [entering] in its improving direction, and the basic variable that would leave. */
    private fun step(
        entering: Int,
        increase: Boolean,
    ): Step? {
        var best: Step? =
            (if (increase) upper[entering]?.let { it - value[entering] } else lower[entering]?.let { value[entering] - it })?.let {
                Step(it, null, null)
            }
        for ((basic, row) in rows) {
            val a = row[entering] ?: continue
            val rising = (a > Rational.ZERO) == increase
            val bound = (if (rising) upper[basic] else lower[basic]) ?: continue
            val room = if (rising) bound - value[basic] else value[basic] - bound
            val amount = room / abs(a)
            val current = best
            // Bland's rule: among equal ratios, a bound flip wins, then the lowest index leaves.
            val tied = current != null && amount == current.amount && current.leaving.let { it != null && basic < it }
            val better = current == null || amount < current.amount || tied
            if (better) best = Step(amount, basic, bound)
        }
        return best
    }

    private fun reducedCosts(objective: Map<Int, Rational>): Map<Int, Rational> {
        val costs = HashMap<Int, Rational>()
        objective.forEach { (j, c) ->
            val row = rows[j]
            if (row == null) {
                costs.add(j, c)
            } else {
                row.forEach { (k, a) -> costs.add(k, c * a) }
            }
        }
        return costs.filterValues { it != Rational.ZERO }
    }

    /** Sets basic [leaving] to [target] by moving nonbasic [entering], then swaps their roles. */
    private fun pivotAndUpdate(
        leaving: Int,
        entering: Int,
        target: DeltaRational,
    ) {
        val coefficient = rows.getValue(leaving).getValue(entering)
        val theta = (target - value[leaving]) / coefficient
        value[leaving] = target
        value[entering] = value[entering] + theta
        rows.forEach { (basic, row) -> if (basic != leaving) row[entering]?.let { value[basic] = value[basic] + theta * it } }
        pivot(leaving, entering)
    }

    private fun pivot(
        leaving: Int,
        entering: Int,
    ) {
        pivots++
        val old = rows.remove(leaving)!!
        val coefficient = old.remove(entering)!!
        val inverse = Rational.ONE / coefficient
        val replacement = HashMap<Int, Rational>()
        replacement[leaving] = inverse
        old.forEach { (k, a) -> replacement[k] = -(a * inverse) }
        rows.values.forEach { row ->
            val factor = row.remove(entering) ?: return@forEach
            replacement.forEach { (k, a) -> row.add(k, factor * a) }
        }
        rows[entering] = replacement
    }

    /** Moves nonbasic [index] to [target], updating the basic variables that depend on it. */
    private fun update(
        index: Int,
        target: DeltaRational,
    ) {
        val change = target - value[index]
        if (change == DeltaRational.ZERO) return
        value[index] = target
        rows.forEach { (basic, row) -> row[index]?.let { value[basic] = value[basic] + change * it } }
    }

    private fun evaluate(row: Map<Int, Rational>): DeltaRational =
        row.entries.fold(DeltaRational.ZERO) { total, (j, a) ->
            total +
                value[j] * a
        }

    private fun clamp(
        index: Int,
        target: DeltaRational,
    ): DeltaRational {
        lower[index]?.let { if (target < it) return it }
        upper[index]?.let { if (target > it) return it }
        return target
    }

    private fun violates(index: Int): Boolean =
        lower[index]?.let { value[index] < it } == true || upper[index]?.let { value[index] > it } == true

    private fun canIncrease(index: Int): Boolean = upper[index]?.let { value[index] < it } ?: true

    private fun canDecrease(index: Int): Boolean = lower[index]?.let { value[index] > it } ?: true

    /** Keeps `low ≤ high` true at δ = [epsilon], halving the room left by their real parts when δ must shrink. */
    private fun tighten(
        epsilon: Rational,
        low: DeltaRational,
        high: DeltaRational,
    ): Rational {
        val gap = high.real - low.real
        val slope = low.delta - high.delta
        if (slope <= Rational.ZERO || gap <= Rational.ZERO) return epsilon
        val limit = gap / slope / Rational.of(2)
        return if (limit < epsilon) limit else epsilon
    }

    private fun MutableMap<Int, Rational>.add(
        key: Int,
        amount: Rational,
    ) {
        val total = (this[key] ?: Rational.ZERO) + amount
        if (total == Rational.ZERO) remove(key) else this[key] = total
    }

    private fun abs(value: Rational): Rational = if (value < Rational.ZERO) -value else value

    private companion object {
        /** Degenerate steps in a row after which [maximize] falls back to Bland's rule. */
        const val DEGENERATE_STREAK = 50
    }

    /** A bound of variable [index] (a column, or slack `columns + r` of row `r`) used with [multiplier] > 0. */
    class Use(
        val index: Int,
        val upper: Boolean,
        val multiplier: Rational,
    )

    /** A primal step: how far the entering variable moves, and the basic variable reaching [target] first, if any. */
    private class Step(
        val amount: DeltaRational,
        val leaving: Int?,
        val target: DeltaRational?,
    )
}
