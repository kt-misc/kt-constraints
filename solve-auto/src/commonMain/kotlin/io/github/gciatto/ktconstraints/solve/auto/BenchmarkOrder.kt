package io.github.gciatto.ktconstraints.solve.auto

import io.github.gciatto.ktconstraints.solve.spi.Platform
import io.github.gciatto.ktconstraints.solve.spi.Runtime
import io.github.gciatto.ktconstraints.solve.spi.feature.ProblemClass

/**
 * Recorded orders from the 2026-12-03 JVM, Node and Linux Native measurements in benchmarks.md.
 * Complete routes precede incomplete routes; median times order each group, with 10% ties retaining the
 * registration order used for that run. Unprovisioned routes have no new measured preference.
 */
internal object BenchmarkOrder {
    private val jvm: Map<ProblemClass, List<String>> =
        mapOf(
            ProblemClass.BINARY_PROGRAM to
                listOf(
                    "kotlin/direct",
                    "choco/direct",
                    "ojalgo/direct",
                    "cp-sat/direct",
                    "scip/or-tools",
                    "highs/or-tools",
                    "highs/direct",
                    "z3/direct",
                ),
            ProblemClass.CP_GLOBALS to
                listOf("cp-sat/direct", "choco/direct", "kotlin/direct", "z3/direct", "scip/or-tools", "highs/or-tools"),
            ProblemClass.LINEAR_INTEGER to
                listOf(
                    "kotlin/direct",
                    "ojalgo/direct",
                    "cp-sat/direct",
                    "scip/or-tools",
                    "highs/or-tools",
                    "highs/direct",
                    "z3/direct",
                    "choco/direct",
                ),
            ProblemClass.LINEAR_PROGRAM to
                listOf("ojalgo/direct", "highs/or-tools", "highs/direct", "scip/or-tools", "kotlin/direct", "z3/direct"),
            ProblemClass.MIXED_INTEGER_PROGRAM to
                listOf("scip/or-tools", "kotlin/direct", "ojalgo/direct", "highs/or-tools", "highs/direct", "z3/direct"),
            ProblemClass.MIXED_INTEGER_QUADRATIC_PROGRAM to listOf("kotlin/direct", "ojalgo/direct"),
            ProblemClass.QUADRATIC_PROGRAM to listOf("ojalgo/direct", "highs/direct", "kotlin/direct"),
            ProblemClass.SMT_BITVECTOR to listOf("kotlin/direct", "z3/direct"),
        )

    private val node: Map<ProblemClass, List<String>> =
        mapOf(
            ProblemClass.BINARY_PROGRAM to listOf("kotlin/direct", "highs/wasm", "z3/wasm"),
            ProblemClass.CP_GLOBALS to listOf("kotlin/direct", "z3/wasm"),
            ProblemClass.LINEAR_INTEGER to listOf("kotlin/direct", "highs/wasm", "z3/wasm"),
            ProblemClass.LINEAR_PROGRAM to listOf("kotlin/direct", "highs/wasm", "z3/wasm"),
            ProblemClass.MIXED_INTEGER_PROGRAM to listOf("kotlin/direct", "highs/wasm", "z3/wasm"),
            ProblemClass.MIXED_INTEGER_QUADRATIC_PROGRAM to listOf("kotlin/direct"),
            ProblemClass.QUADRATIC_PROGRAM to listOf("highs/wasm", "kotlin/direct"),
            ProblemClass.SMT_BITVECTOR to listOf("kotlin/direct", "z3/wasm"),
        )

    private val native: Map<ProblemClass, List<String>> =
        mapOf(
            ProblemClass.BINARY_PROGRAM to listOf("kotlin/direct", "highs/native", "z3/native"),
            ProblemClass.CP_GLOBALS to listOf("kotlin/direct", "z3/native"),
            ProblemClass.LINEAR_INTEGER to listOf("kotlin/direct", "highs/native", "z3/native"),
            ProblemClass.LINEAR_PROGRAM to listOf("highs/native", "kotlin/direct", "z3/native"),
            ProblemClass.MIXED_INTEGER_PROGRAM to listOf("kotlin/direct", "highs/native", "z3/native"),
            ProblemClass.MIXED_INTEGER_QUADRATIC_PROGRAM to listOf("kotlin/direct"),
            ProblemClass.QUADRATIC_PROGRAM to listOf("highs/native", "kotlin/direct"),
            ProblemClass.SMT_BITVECTOR to listOf("kotlin/direct", "z3/native"),
        )

    /** Preferences by runtime; browser execution was not measured and retains registration order. */
    fun forPlatform(platform: Platform): Map<ProblemClass, List<String>> =
        when (platform.runtime) {
            Runtime.JVM -> jvm
            Runtime.NODE -> node
            Runtime.NATIVE -> native
            Runtime.BROWSER -> emptyMap()
        }
}
