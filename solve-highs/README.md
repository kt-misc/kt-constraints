# :solve-highs

Direct HiGHS routes for LP, MILP and continuous convex QP, alongside the JVM's `highs/or-tools`:

| Route | Backend | Platform | Runtime |
|---|---|---|---|
| `highs/direct` | `HighsDirectBackend(libraryPath)` | JVM | JNA; `KT_CONSTRAINTS_HIGHS_LIBRARY`, else HiGHS bundled in the OR-Tools runtime jar (always the bundled one on macOS) |
| `highs/native` | `HighsNativeBackend(libraryPath)` | Kotlin/Native | HiGHS C library loaded at run time from `KT_CONSTRAINTS_HIGHS_LIBRARY`, else `libhighs.so`/`.dylib`/`.dll` on the loader path |
| `highs/wasm` | `HighsJsBackend.load()` | JavaScript (Node and browsers) | the `highs` npm module (HiGHS compiled to WebAssembly) |

All share exact linear and quadratic model translation (see `:solve-linear`) and solve in floating point. Models with reals
need `SolveOptions.numericTolerance`, and strict real inequalities are rejected. Every answer is read back exactly:
integer variables are rounded only within the integrality tolerance, and an answer exceeding a bound or constraint
beyond the feasibility tolerance (exactly zero for integer-only models) is an error.

The JVM default extracts HiGHS and sibling libraries from OR-Tools 9.15's runtime jar on Linux x64, macOS
Arm64 and Windows x64. An explicit constructor path overrides the environment variable. Availability reports
missing resources, unsupported hosts and loader failures without throwing. Only one C library path can be loaded
per process; use separate JVMs to test different versions.

OR-Tools bundles HiGHS 1.12, whose QP solver cannot be interrupted by callbacks. Use a finite timeout to bound
QP cancellation and closure on that version. HiGHS 1.16 adds the QP interrupt callback; JVM and Native use it,
alongside simplex, IPM and MIP callbacks, and await blocking work on coroutine cancellation. Native applications
provision their own C library. Native CI uses HiGHS 1.16 with its sibling `libblastrampoline`.

Solve deadlines include model translation and adapter setup. Exhausting the budget before execution returns
`UNKNOWN`/`TIMEOUT`. Incremental sessions retain assertions and resolve each snapshot with a fresh engine.
Node Wasm execution owns a terminable worker; browsers run synchronously and need a finite engine timeout.
