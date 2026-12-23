package io.github.gciatto.ktconstraints.solve.auto

import io.github.gciatto.ktconstraints.solve.spi.Platform
import io.github.gciatto.ktconstraints.solve.spi.Runtime
import io.github.gciatto.ktconstraints.solve.spi.feature.ProblemClass
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.io.File

/**
 * Recomputes [BenchmarkOrder] from the raw route rows committed under `documentation/benchmarks`, so the installed
 * orders cannot drift from the data. After a new run, replace the CSV files and paste the printed table on failure.
 */
class BenchmarkOrderDerivationSpec :
    FunSpec({
        val data = File("../documentation/benchmarks")
        val date = "2026-12-03"
        val registration =
            mapOf(
                Runtime.JVM to
                    listOf(
                        "cp-sat/direct",
                        "choco/direct",
                        "kotlin/direct",
                        "ojalgo/direct",
                        "z3/direct",
                        "scip/or-tools",
                        "highs/or-tools",
                        "highs/direct",
                    ),
                Runtime.NODE to listOf("kotlin/direct", "highs/wasm", "gecode/minizinc-js-cli", "z3/wasm"),
                Runtime.NATIVE to listOf("kotlin/direct", "highs/native", "z3/native"),
            )

        for ((runtime, order) in registration) {
            test("benchmark-order/${runtime.name.lowercase()}-matches-the-recorded-rows") {
                val file = data.resolve("routes-$date-${runtime.name.lowercase()}.csv")
                val derived = BenchmarkOrderDerivation.derive(file.readLines().drop(1), order)
                val installed = BenchmarkOrder.forPlatform(Platform(runtime, "linux"))
                if (derived != installed) println(BenchmarkOrderDerivation.render(derived))
                installed shouldBe derived
            }
        }

        test("benchmark-order/derivation-puts-complete-routes-first-and-keeps-registration-order-in-ties") {
            fun row(
                route: String,
                solved: Int,
                median: Int,
            ) = "ROUTE,jvm-linux,f,LINEAR_PROGRAM,1,1,1,1,$route,0,$solved,5,$median,0,0,3"
            val rows = listOf(row("a", 5, 105), row("b", 5, 100), row("c", 4, 1), row("d", 5, 300))
            BenchmarkOrderDerivation.derive(rows, listOf("a", "b", "c", "d")) shouldBe
                mapOf(ProblemClass.LINEAR_PROGRAM to listOf("a", "b", "d", "c"))
        }
    })
