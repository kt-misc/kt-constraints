package io.github.gciatto.ktconstraints.solve.kotlin.lp

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.yield
import kotlin.time.TimeSource

/** Polls every numerical step, batching event-loop yields so small pivots retain their normal cost. */
internal class SearchCheckpoint(
    private val stopped: () -> Boolean,
) {
    private var yielded = TimeSource.Monotonic.markNow()

    suspend fun poll() {
        if (yielded.elapsedNow().inWholeMilliseconds >= YIELD_MILLIS) {
            yield()
            yielded = TimeSource.Monotonic.markNow()
        }
        currentCoroutineContext().ensureActive()
        if (stopped()) throw SimplexStopped()
    }

    private companion object {
        const val YIELD_MILLIS = 10L
    }
}
