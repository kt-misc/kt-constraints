package io.github.gciatto.ktconstraints.solve.auto

import io.github.gciatto.ktconstraints.solve.spi.feature.ProblemClass

/**
 * The selection rule of benchmarks.md applied to `ROUTE,` rows: per class, routes that solved every seed precede the
 * others; within each group, the fastest remaining median of row medians opens a band up to 110% of it, ordered by
 * registration, and the rule repeats on what is left.
 */
internal object BenchmarkOrderDerivation {
    private const val BAND = 1.1

    fun derive(
        rows: List<String>,
        registration: List<String>,
    ): Map<ProblemClass, List<String>> {
        val cells = rows.filter { it.isNotBlank() }.map { it.split(',') }
        return cells
            .groupBy { ProblemClass.valueOf(it[3]) }
            .toSortedMap(compareBy { it.name })
            .mapValues { (_, classRows) ->
                val routes = classRows.groupBy { it[8] }
                val median = routes.mapValues { (_, r) -> median(r.map { it[12].toDouble() }) }
                val complete = routes.mapValues { (_, r) -> r.sumOf { it[10].toInt() } == r.sumOf { it[11].toInt() } }
                listOf(true, false).flatMap { group -> banded(routes.keys.filter { complete[it] == group }, median, registration) }
            }
    }

    private fun banded(
        routes: List<String>,
        median: Map<String, Double>,
        registration: List<String>,
    ): List<String> {
        val result = mutableListOf<String>()
        var remaining = routes
        while (remaining.isNotEmpty()) {
            val fastest = remaining.minOf { median.getValue(it) }
            val band = remaining.filter { median.getValue(it) <= fastest * BAND }
            result += band.sortedBy { registration.indexOf(it).let { index -> if (index < 0) Int.MAX_VALUE else index } }
            remaining = remaining - band.toSet()
        }
        return result
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2
    }

    /** Kotlin source for a [BenchmarkOrder] table. */
    fun render(order: Map<ProblemClass, List<String>>): String =
        order.entries.joinToString("\n") { (problemClass, routes) ->
            "ProblemClass.$problemClass to listOf(${routes.joinToString { "\"$it\"" }}),"
        }
}
