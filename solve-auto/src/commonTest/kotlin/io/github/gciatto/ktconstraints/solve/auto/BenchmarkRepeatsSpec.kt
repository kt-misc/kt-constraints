package io.github.gciatto.ktconstraints.solve.auto

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Seed timing aggregates fresh solves and preserves failures. */
class BenchmarkRepeatsSpec :
    FunSpec({
        test("repeats/median-of-three-fresh-solves") {
            var calls = 0
            repeatedMeasurement(3) { listOf(9L, 1L, 5L)[calls++] } shouldBe 5L
            calls shouldBe 3
        }
        test("repeats/a-failure-makes-the-seed-unsolved-without-more-repeats") {
            var calls = 0
            repeatedMeasurement(3) { listOf(2L, -1L, 4L)[calls++] } shouldBe -1L
            calls shouldBe 2
        }
        test("repeats/even-count-averages-middle-pair") {
            var calls = 0
            repeatedMeasurement(4) { listOf(10L, 2L, 4L, 8L)[calls++] } shouldBe 6L
        }
        test("repeats/default-single-solve") {
            repeatedMeasurement(1) { 7L } shouldBe 7L
        }
    })
