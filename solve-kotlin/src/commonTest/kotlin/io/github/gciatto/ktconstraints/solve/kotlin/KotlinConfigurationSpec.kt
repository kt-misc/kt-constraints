package io.github.gciatto.ktconstraints.solve.kotlin

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Worker counts are explicit, positive and sequential by default. */
class KotlinConfigurationSpec :
    FunSpec({
        test("defaults to one worker") { KotlinConfiguration().workers shouldBe 1 }
        test("accepts parallel workers") { KotlinConfiguration(workers = 4).workers shouldBe 4 }
        test("rejects nonpositive worker counts") {
            for (workers in listOf(0, -1)) {
                shouldThrow<IllegalArgumentException> { KotlinConfiguration(workers = workers) }
            }
        }
    })
