# ojAlgo on the JVM

`:solve-ojalgo` (artifact `kt-constraints-solve-ojalgo`) provides `OjAlgoBackend()` and the descriptor
`OjAlgoRoutes.DIRECT`, with route ID `ojalgo/direct`. It uses ojAlgo 57.7.0's `ExpressionsBasedModel`, a pure
JVM library without a native solver installation. There are no JS or Native targets.

## Models and evidence

The route solves LP, MILP, continuous convex QP and convex MIQP, minimizing or maximizing over affine
constraints. It preserves integer columns, bounds, equalities and non-strict inequalities. Nonconvex
quadratic objectives, strict real inequalities, globals, reification and sparse integer domains are rejected
by support checks. It offers batch solving and streams with at most one incumbent, without enumeration,
incremental sessions or stores.

Models using reals require explicit `SolveOptions.numericTolerance`, as on the direct HiGHS routes.
Returned integer values are checked for integrality, and the complete assignment is checked exactly against
the lowered bounds and rows within the caller's tolerance before projection. The original objective is
evaluated exactly on that assignment. Integer-only models must satisfy their decoded rows exactly.

Optimality, infeasibility and unboundedness rely on ojAlgo's numerical evidence, without rational proof
certificates. Only `OPTIMAL` and `DISTINCT` engine states establish optimality; a satisfaction model returns
`FEASIBLE`. Other states retain a checked incumbent as `FEASIBLE`, or return `UNKNOWN` without one.

## Limits and automatic selection

`SolveOptions.timeoutMillis` sets both ojAlgo time limits in milliseconds. A zero budget returns
`UNKNOWN` with `TIMEOUT` before execution. Cancellation interrupts the solve thread and ojAlgo's
branch-and-bound worker futures; the worker owns and disposes its model.
Results go through the same floating-point stream as HiGHS, including its handling of other engine
statuses: see [HiGHS](highs.md).

The JVM default bundle registers ojAlgo after Kotlin and before Z3. In the
[repeated route benchmarks](../../reference/benchmarks.md#repeated-route-selection-2026-12-02) it is the fastest
JVM route for `QUADRATIC_PROGRAM` and `LINEAR_PROGRAM`, so the default loader prefers it there once a numeric
tolerance makes it eligible; Kotlin stays first for MIQP, where ojAlgo timed out on the larger coupled lots.
See [solvers and routes](../../reference/solvers-and-routes.md) and [automatic selection](selection.md).

The shared running-search contracts cover integer, real-objective mixed-integer and convex mixed-integer
quadratic models. After coroutine cancellation they close the solver and wait for its dedicated JVM worker to
exit before checking a fresh solve. See [route guarantees](../../how-to/limits-and-cancellation.md#route-guarantees).
