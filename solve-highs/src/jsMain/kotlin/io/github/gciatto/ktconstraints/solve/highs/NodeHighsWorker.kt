package io.github.gciatto.ktconstraints.solve.highs

import io.github.gciatto.ktconstraints.solve.spi.exception.BackendExecutionException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.await
import kotlinx.coroutines.withContext
import kotlin.js.Promise

/** Owns one Node worker, including its termination acknowledgement; no Wasm search runs on the event loop. */
internal class NodeHighsWorker {
    private var worker: dynamic = null
    private var termination: Promise<dynamic>? = null
    private var interrupted = false
    private val answer = CompletableDeferred<dynamic>()

    suspend fun solve(
        input: dynamic,
        options: dynamic,
    ): dynamic {
        val importModule: dynamic = js("(specifier) => import(specifier)")
        val threads = importModule("node:worker_threads").unsafeCast<Promise<dynamic>>().await()
        val local: dynamic = js("typeof require === 'function' ? require.resolve('highs') : null")
        val path: dynamic =
            if (local != null) {
                local
            } else {
                val modules = importModule("node:module").unsafeCast<Promise<dynamic>>().await()
                modules.createRequire(js("process.cwd() + '/'")).resolve("highs")
            }
        if (interrupted) return null
        val config: dynamic = js("({eval: true, workerData: {}})")
        config.workerData.path = path
        config.workerData.input = input
        config.workerData.options = options
        worker = js("Reflect.construct")(threads.Worker, arrayOf(SOURCE, config))
        worker.on("message") { message: dynamic -> answer.complete(message) }
        worker.on("error") { failure: dynamic ->
            answer.completeExceptionally(BackendExecutionException("HiGHS worker failed: $failure"))
        }
        worker.on("exit") { code: dynamic ->
            if (!answer.isCompleted) answer.completeExceptionally(BackendExecutionException("HiGHS worker exited: $code"))
        }
        return try {
            answer.await()
        } finally {
            terminate()
            withContext(NonCancellable) { termination?.await() }
        }
    }

    fun interrupt() {
        interrupted = true
        answer.complete(null)
        terminate()
    }

    private fun terminate() {
        if (worker != null && termination == null) termination = worker.terminate().unsafeCast<Promise<dynamic>>()
    }

    private companion object {
        // The worker receives only structured numeric data; source-model validation remains on the calling thread.
        const val SOURCE = """
            const { parentPort, workerData } = require('node:worker_threads');
            const load = require(workerData.path);
            Promise.resolve((load.default || load)()).then(highs => {
                const model = highs.createModel(workerData.input);
                try {
                    model.options.set(workerData.options);
                    model.run();
                    const status = model.getModelStatus();
                    const primal = model.info.get('primal_solution_status');
                    const values = status === 6 ? [] : primal === 2 ? Array.from(model.getSolution().colValue) : null;
                    parentPort.postMessage({status, values});
                } finally {
                    model.dispose();
                }
            }).catch(error => { throw error; });
        """
    }
}
