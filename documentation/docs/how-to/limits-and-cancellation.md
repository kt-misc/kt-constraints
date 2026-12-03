# Set limits and cancel a search

## Set the execution budget

Pass `SolveOptions(timeoutMillis = ..., solutionLimit = ...)` to Kotlin batch APIs.
Timeouts are non-negative milliseconds; a solution limit must be positive. Omitted values
mean no limit requested through that option. Check whole-model support with the same options:
some routes require a finite budget or restrict limits.

A zero budget must not produce a feasibility claim:

```kotlin
--8<-- "solve-auto/src/commonTest/kotlin/io/github/gciatto/ktconstraints/solve/auto/examples/howto/ModelStyles.kt:imports"

--8<-- "solve-auto/src/commonTest/kotlin/io/github/gciatto/ktconstraints/solve/auto/examples/howto/ModelStyles.kt:limits"
```

For Java, pass `new SolveOptions(1_000L, null)` to `solve` or `solveAsync`;
see the [tested asynchronous optimization example](optimize.md).
For TypeScript, the positional arguments are `solve(model, timeoutMillis?, solutionLimit?, signal?)`.
A **session** retains assertions between checks; its checks accept a per-check timeout, rather
than batch `SolveOptions`. See [incremental sessions](incremental-sessions.md).

Read both the result status and termination reason. A timeout with an incumbent may be
`FEASIBLE` with `TIMEOUT`; it is not an optimality proof. Without a witness or proof,
expect `UNKNOWN`. See [results and statuses](../reference/results-and-statuses.md).

## Cancel work owned by your application

The Kotlin examples are complete helper functions. Call a `suspend` helper from a coroutine or another
suspending function. The shown imports also cover later Kotlin helpers on this page.

=== "Kotlin"

    Cancel the coroutine running `solve` or `check`, or explicitly cancel an open stream.
    Keep the solver and stream in `use` blocks. This JVM example stops after its first event:

    ```kotlin
    --8<-- "solve-auto/src/jvmTest/kotlin/io/github/gciatto/ktconstraints/solve/auto/examples/howto/SolverTasks.kt:imports"

    --8<-- "solve-auto/src/jvmTest/kotlin/io/github/gciatto/ktconstraints/solve/auto/examples/howto/SolverTasks.kt:cancel"
    ```

=== "Java"

    Cancel the `CompletableFuture` returned by `solveAsync` with `cancel(true)`:

    ```java
    --8<-- "interop-java/src/test/java/io/github/gciatto/ktconstraints/interop/examples/howto/SolverTasks.java:cancel"
    ```

    This example immediately cancels a search proving that 13 objects cannot occupy 12 distinct positions. Its `check` helper throws
    on a wrong result.
    Closing `BlockingSolver` cancels its pending futures and closes the solver, but not its backend:
    close the backend in the same try-with-resources statement.
    For blocking calls, interrupt the calling thread. Close `BlockingSolutionStream`
    when leaving iteration early; try-with-resources handles this on exceptions too.

=== "TypeScript"

    Supply an `AbortSignal`. Aborting rejects the solve Promise; handle the rejection.
    Here the signal is already aborted, so the example does not depend on search timing:

    ```typescript
    --8<-- "interop-js/src/test/typescript/examples/howto-cancel.mts:cancel"
    ```

    The example runs inside a loaded Z3 backend with a solver created by `backend.createSolver()`;
    both are closed in its enclosing `finally` block. For a running search, call
    `controller.abort()` from your cancel button or another application event.

A Java future wait timeout does not itself cancel that future: use the solver's time
budget or cancel explicitly. TypeScript `Promise.race` likewise does not stop its losing
search. When stopping a stream early, close it rather than simply abandoning it.

Closing an automatic solver cancels its active batch jobs and closes its streams and sessions. Fallback
attempts share one remaining deadline; races cancel their losing jobs and wait for their cleanup.
Coroutine cancellation propagates to the selected routes rather than becoming an `UNKNOWN` fallback attempt.

OR-Tools cannot interrupt its HiGHS integration. Closing returns promptly, but the native call
may continue until its mandatory backend time limit. See [OR-Tools MIP](../explanation/backends/or-tools-mip.md).

See [enumeration](enumerate-solutions.md) for completion events and
[configuration](../reference/configuration.md) for backend-specific tuning.

## Route guarantees

Running-search contracts use a dense market-split model that remains unproved at a five-second budget.
They check a 300 ms deadline with three seconds of wall-clock slack, cancellation after 200 ms, and solver
closure during stream consumption. MILP-capable routes also exercise a real objective with explicit numeric
tolerance where required; mixed-integer quadratic routes exercise a convex objective. Incremental routes
exercise running `check` and `optimize` calls. JVM checks additionally wait for observable dedicated solver
threads to exit after cancellation and closure. Continuous LP/QP workloads are not calibrated by this market-split suite. These thresholds are regression guards, not real-time guarantees.

| Route | Deadline and stopping mechanism |
|---|---|
| Pure Kotlin | Monotonic budget and close probes; coroutine checkpoints in SAT, simplex, branch and bound, active-set steps and exact elimination |
| Z3 JVM / Native / Wasm | Engine timeout; context interrupt on cancellation or closure, with context lifetime managed separately from the active call |
| CP-SAT / Choco | Engine time limit and stop probes; active searches are stopped when their streams close |
| SCIP through OR-Tools | Engine time limit and `interruptSolve` |
| HiGHS through OR-Tools | Caller timeout bounded by the mandatory backend limit; closing the stream ends consumption promptly, but CPU work may continue until the limit |
| ojAlgo | Engine time limits and interruption of its worker thread |
| HiGHS Native | Engine time limit; simplex/IPM/MIP interrupt callbacks on an IO thread. Continuous QP does not invoke those callbacks and cannot be interrupted promptly |
| HiGHS Wasm on Node | Engine time limit plus an outer deadline; cancellation and closure terminate the owning worker and await its exit |
| HiGHS Wasm in browsers | Synchronous engine time limit; the event loop cannot deliver cancellation or closure during a running solve |
| MiniZinc processes / browser Wasm | Process-group termination or upstream worker cancellation; real-runtime contracts run only when the corresponding runtime is requested |

Synchronous model inspection, lowering and individual arbitrary-precision operations have coarser interruption
granularity than search loops. Browser HiGHS requires a finite timeout to bound a running call: an `AbortSignal`
or coroutine timer on the blocked event loop cannot interrupt it. Node's worker implementation requires
`worker_threads` and resolution of the installed `highs` package; it does not provide a browser worker bundle.
