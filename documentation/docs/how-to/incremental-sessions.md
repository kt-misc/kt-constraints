# Use incremental sessions

## 1. Start from a satisfaction model

Every implemented route exposes `INCREMENTAL_ASSERTIONS` and `INCREMENTAL_OPTIMIZATION`. Runtime availability and model support still apply.
Kotlin's `IncrementalConstraintSolver.openSession(model)` opens a session over the model's
variables and assertions. Java and TypeScript expose `solver.openSession(model)`.
Use `session.check()` for satisfaction and `session.minimize(expr)` or `session.maximize(expr)` for optimization (section 4).

## 2. Add a reversible frame and check it

Take a checkpoint with `push()`, add trial assertions, and restore with `popTo(checkpoint)`.
This example temporarily contradicts `x >= 1`, then restores the original assertions.
Kotlin and TypeScript also check a temporary assumption and inspect its unsat core.

The Kotlin examples are complete helper functions. Call a `suspend` helper from a coroutine or another
suspending function. The shown imports also cover later Kotlin helpers on this page.

=== "Kotlin"

    ```kotlin
    --8<-- "solve-auto/src/jvmTest/kotlin/io/github/gciatto/ktconstraints/solve/auto/examples/howto/SolverTasks.kt:imports"

    --8<-- "solve-auto/src/jvmTest/kotlin/io/github/gciatto/ktconstraints/solve/auto/examples/howto/SolverTasks.kt:session"
    ```

=== "Java"

    ```java
    --8<-- "interop-java/src/test/java/io/github/gciatto/ktconstraints/interop/examples/howto/SolverTasks.java:session"
    ```

=== "TypeScript"

    ```typescript
    --8<-- "interop-js/src/test/typescript/examples/howto-session.mts:session"
    ```

The Kotlin version uses `Z3Backend` and standard `check`; Java's `check` helper throws on
a wrong result. TypeScript imports `ModelBuilder`, `int` and `loadZ3` from the
[installed package](install.md), and runs the snippet inside a created solver's lifetime.
Close the outer solver and loaded JS backend as well as the session.

## 3. Interpret the check and restore safely

`CheckStatus` is `SATISFIABLE`, `UNSATISFIABLE` or `UNKNOWN`. An assignment is available
for a satisfiable check. Assumptions apply to that check only; they are not posted assertions.
On supporting routes, an unsat core is a subset of those assumptions, not necessarily a
minimal subset. Keep their expression objects if you need to map the core to application labels.

A checkpoint belongs to one session. Restoring it invalidates that checkpoint and all
newer ones. Do not reuse stale checkpoints or transfer them to another session.
Variables introduced with `session.intVar(name, min, max)` in a frame are forgotten when that frame is popped.
Await each check before starting another operation on the same session.

Set per-check `timeoutMillis` and use [cancellation](limits-and-cancellation.md) for
interactive workloads. If you need domain inspection and application-owned search,
use a [constraint store](constraint-stores.md). Repeated session checks do not constitute
native domain propagation. See [solving modes](../explanation/solving-modes.md).

## 4. Re-optimize as the session changes

Routes with `INCREMENTAL_OPTIMIZATION` optimize the active assertions on demand:
`session.minimize(expression, assumptions, timeoutMillis)` and `session.maximize(...)` for integer or real
expressions in Kotlin and Java; `minimize`, `maximize`,
`minimizeReal` and `maximizeReal` in TypeScript. `session.check(...)` is the satisfaction counterpart, and
`session.intVar(name, min, max)` declares a fresh integer variable in the current frame. The objective and the assumptions hold for that call only, so the
same session can be edited, checked and optimized again. The result is a `SolveResult` (TypeScript: `Outcome`) with
the meaning of a batch solve: `OPTIMAL` with the optimum, `FEASIBLE` with an incumbent and any available bound proven so far
when a limit stops it, `INFEASIBLE`, `UNBOUNDED` or `UNKNOWN`.

=== "Kotlin"

    ```kotlin
    --8<-- "solve-auto/src/jvmTest/kotlin/io/github/gciatto/ktconstraints/solve/auto/examples/howto/SolverTasks.kt:session-optimization"
    ```

=== "Java"

    ```java
    --8<-- "interop-java/src/test/java/io/github/gciatto/ktconstraints/interop/examples/howto/SolverTasks.java:session-optimization"
    ```

=== "TypeScript"

    ```typescript
    --8<-- "interop-js/src/test/typescript/examples/howto-session.mts:session-optimization"
    ```

Pass `SolveOptions` to `check(assumptions, options)` or `optimize(objective, assumptions, options)` for the same timeout, solution limit, backend tuning and numeric tolerance as batch solving. Floating-point real routes require `numericTolerance`; checks clear any objective inherited from the source model. Existing timeout overloads remain available.

Java offers these overloads on `BlockingSession`, including `checkAsync` and `optimizeAsync`. TypeScript offers `checkWithOptions`, `minimizeWithOptions`, `maximizeWithOptions`, `minimizeRealWithOptions` and `maximizeRealWithOptions`; each accepts an options object after the assumptions array.

Kotlin retains its compiled SAT definitions and learned clauses for native checks and integer search. Linear and convex quadratic optimization, including mixed-integer QP, solve a snapshot through the batch path. Calls with additional execution options also use that path. Z3 retains its native context for ordinary checks and optimization; real products and additional execution options use its batch path, with the same evidence restrictions as ordinary solving.

CP-SAT, Choco, SCIP/HiGHS through OR-Tools, HiGHS Wasm/Native, ojAlgo and MiniZinc keep the assertion stack and declarations but re-solve a snapshot on every call. They retain no learned search state and return no assumption core.

`AutoBackend` ranks the active snapshot on every call, retaining native route sessions where eligible and following the configured batch fallback or race strategy with the remaining deadline. Results identify the answering route and include skipped or failed routes in metadata.
