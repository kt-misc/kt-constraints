package io.github.gciatto.ktconstraints.test.solve

import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay
import kotlin.time.TimeSource

internal actual suspend fun awaitSolverWorkers(engine: String) {
    val name =
        when (engine) {
            "z3" -> "kt-constraints-z3"
            "cp-sat" -> "kt-constraints-cp-sat"
            "scip" -> "kt-constraints-mip"
            "highs" -> "kt-constraints-highs"
            "ojalgo" -> "kt-constraints-ojalgo"
            else -> return
        }

    fun running() = Thread.getAllStackTraces().keys.any { it.isAlive && it.name == name }
    val started = TimeSource.Monotonic.markNow()
    while (running() && started.elapsedNow().inWholeMilliseconds < 3_000) delay(10)
    running() shouldBe false
}
