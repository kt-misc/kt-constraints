package io.github.gciatto.ktconstraints.solve.minizinc

import io.github.gciatto.ktconstraints.model.ConstraintModel
import io.github.gciatto.ktconstraints.solve.SolveOptions
import io.github.gciatto.ktconstraints.solve.result.TerminationReason
import io.github.gciatto.ktconstraints.solve.spi.exception.BackendUnavailableException
import io.github.gciatto.ktconstraints.solve.spi.withSolver
import io.github.gciatto.ktconstraints.solve.stream.SolutionFound
import io.github.gciatto.ktconstraints.test.solve.incrementalBackendContract
import io.github.gciatto.ktconstraints.test.solve.solverContract
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.yield
import kotlin.time.Duration.Companion.seconds

/** Same real contracts for Node CLI and browser Wasm; route identity records which actually ran. */
class MiniZincJsSpec :
    FunSpec({
        val browser = js("typeof window !== 'undefined'") as Boolean
        val executable =
            if (browser) {
                null
            } else {
                js(
                    "typeof process !== 'undefined' ? process.env.MINIZINC_EXECUTABLE || null : null",
                ) as String?
            }
        if (!browser && executable == null) {
            test("requires-requested-node-cli-or-browser-wasm").config(enabled = false) {}
        } else {
            var backend: MiniZincJsBackend? = null
            val load: suspend () -> MiniZincJsBackend = {
                if (browser) {
                    val origin = js("globalThis.location.origin") as String
                    MiniZincJsBackend.loadBrowser(
                        "$origin/minizinc/minizinc-worker.js",
                        "$origin/minizinc/minizinc.wasm",
                        "$origin/minizinc/minizinc.data",
                    )
                } else {
                    MiniZincJsBackend.loadNode(requireNotNull(executable))
                }
            }
            var loadFailure: Throwable? = null
            // Kotest JS drops a spec whose beforeSpec throws, so report load failures from every test instead.
            beforeSpec { backend = runCatching { load() }.onFailure { loadFailure = it }.getOrNull() }
            val loaded = { backend ?: throw IllegalStateException("MiniZinc JS runtime did not load: $loadFailure", loadFailure) }
            afterSpec { backend?.close() }
            include(solverContract { loaded().createSolver() })
            include(incrementalBackendContract(floatingPoint = false, globals = true, quadratic = false) { loaded() })
            test("js/route-identifies-the-actual-transport") {
                val selected = loaded()
                selected.descriptor.id shouldBe if (browser) "chuffed/minizinc-wasm" else "gecode/minizinc-js-cli"
                selected.withSolver { solver ->
                    solver.solve(ConstraintModel.empty()).descriptor shouldBe selected.descriptor
                }
            }
            test("js/early-close-cancels-a-real-enumeration") {
                val model =
                    ConstraintModel.of {
                        intVar("x", 0..1_000_000)
                    }
                loaded().withSolver { solver ->
                    val stream = solver.solutions(model)
                    (stream.next() is SolutionFound) shouldBe true
                    stream.close()
                    stream.terminalResult?.terminationReason shouldBe TerminationReason.CANCELLED
                }
            }
            test("js/rejects-a-transport-for-the-wrong-environment") {
                val failure =
                    shouldThrow<IllegalStateException> {
                        if (browser) MiniZincJsBackend.loadNode() else MiniZincJsBackend.loadBrowser("worker", "wasm", "data")
                    }
                failure.message shouldBe if (browser) "Node CLI loading requires Node.js" else "Wasm loading requires a browser"
            }
            test("js/backend-close-cancels-streams-and-allows-a-new-runtime-owner") {
                val selected = loaded()
                val solver = selected.createSolver()
                val model =
                    ConstraintModel.of {
                        intVar("x", 0..1_000_000)
                    }
                val stream = solver.solutions(model)
                (stream.next() is SolutionFound) shouldBe true
                selected.close()
                selected.close()
                selected.availability().available shouldBe false
                stream.terminalResult?.terminationReason shouldBe TerminationReason.CANCELLED
                shouldThrow<IllegalStateException> { solver.solutions(ConstraintModel.empty()) }
                solver.close()
                backend = load()
                loaded().availability().available shouldBe true
            }
            test("js/node-backend-close-lets-cancelled-cli-runs-remove-temporary-files").config(enabled = !browser) {
                val fs = js("process.getBuiltinModule('node:fs')")
                val previous = js("process.env.TMPDIR")
                val isolated = fs.mkdtempSync(js("process.getBuiltinModule('node:os').tmpdir()") + "/kt-constraints-") as String
                val restore = { if (previous == null) js("delete process.env.TMPDIR") else js("process.env").TMPDIR = previous }
                js("process.env").TMPDIR = isolated
                try {
                    val selected = loaded()
                    val model =
                        ConstraintModel.of {
                            intVar("x", 0..1_000_000)
                        }
                    val stream = selected.createSolver().solutions(model)
                    (stream.next() is SolutionFound) shouldBe true
                    selected.close()
                    restore()
                    backend = load()
                    // The SDK removes its own run directory asynchronously after emitting exit.
                    eventually(2.seconds) { (fs.readdirSync(isolated) as Array<String>).toList() shouldBe emptyList() }
                } finally {
                    restore()
                    fs.rmSync(isolated, js("({recursive: true, force: true})"))
                }
            }
            test("js/browser-close-while-a-run-starts-raises-no-page-error").config(enabled = browser) {
                val errors = mutableListOf<String>()
                val listener: (dynamic) -> Unit = { event -> errors += "${event.message}" }
                js("window").addEventListener("error", listener)
                try {
                    val selected = loaded()
                    val model =
                        ConstraintModel.of {
                            intVar("x", 0..1_000_000)
                        }
                    val stream = selected.createSolver().solutions(model)
                    coroutineScope {
                        // Starting a run spawns a replacement pool worker that loads asynchronously.
                        val first = async { runCatching { stream.next() } }
                        yield()
                        selected.close()
                        first.await()
                    }
                    backend = load()
                    delay(1_000)
                    errors shouldBe emptyList()
                } finally {
                    js("window").removeEventListener("error", listener)
                }
            }
            test("js/node-missing-executable-is-unavailable-rather-than-a-process-crash").config(enabled = !browser) {
                loaded().close()
                shouldThrow<BackendUnavailableException> { MiniZincJsBackend.loadNode("/nonexistent/kt-constraints/minizinc") }
                backend = load()
            }
            test("js/owned-deadline-stops-real-execution") {
                val model =
                    ConstraintModel.of {
                        intVar("x", 0..1_000_000)
                    }
                loaded().withSolver { solver ->
                    solver.solve(model, SolveOptions(timeoutMillis = 10)).terminationReason shouldBe TerminationReason.TIMEOUT
                }
            }
        }
    })
