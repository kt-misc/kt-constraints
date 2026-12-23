# Backend availability by platform

Each ✅ below records real-engine test coverage described by the repository validation record or the CI jobs below. Requested runtime suites fail when their engine is missing or misbehaves. Every job is in `.github/workflows/ci.yml`, generated from `gha.config.yaml`; see [CI pipeline](ci-pipeline.md). — means no implementation for this platform; a blank cell means runtime coverage has not been established.

| Route (`engine/route`)        | JVM Linux | JVM macOS arm64 | JVM Windows | Node | Chromium | Native Linux x64 | Native macOS arm64 | Native Windows x64 |
|-------------------------------|:---------:|:---------------:|:-----------:|:----:|:--------:|:----------------:|:------------------:|:------------------:|
| `z3/direct`                   | ✅        | ✅              | ✅          | —    | —        | —                | —                  | —                  |
| `cp-sat/direct`               | ✅        | ✅              | ✅          | —    | —        | —                | —                  | —                  |
| `choco/direct`                | ✅        | ✅              | ✅          | —    | —        | —                | —                  | —                  |
| `scip/or-tools`               | ✅        | ✅              | ✅          | —    | —        | —                | —                  | —                  |
| `highs/or-tools`              | ✅        | ✅              | ✅          | —    | —        | —                | —                  | —                  |
| `highs/direct`                | ✅        |                 |             | —    | —        | —                | —                  | —                  |
| `ojalgo/direct`               | ✅        |                 |             | —    | —        | —                | —                  | —                  |
| `z3/wasm`                     | —         | —               | —           | ✅   | ✅       | —                | —                  | —                  |
| `z3/native`                   | —         | —               | —           | —    | —        | ✅               | ✅                 | ✅                 |
| `highs/native`                | —         | —               | —           | —    | —        | ✅               |                    |                    |
| `highs/wasm`                  | —         | —               | —           | ✅   |          | —                | —                  | —                  |
| `gecode/minizinc`             | ✅        |                 |             | —    | —        | ✅               |                    | —                  |
| `chuffed/minizinc`            | ✅        |                 |             | —    | —        | ✅               |                    | —                  |
| `cp-sat/minizinc`             | ✅        |                 |             | —    | —        | ✅               |                    | —                  |
| `highs/minizinc`              | ✅        |                 |             | —    | —        | ✅               |                    | —                  |
| `cbc/minizinc`                | ✅        |                 |             | —    | —        | ✅               |                    | —                  |
| `gecode/minizinc-js-cli`      | —         | —               | —           | ✅   | —        | —                | —                  | —                  |
| `chuffed/minizinc-wasm`       | —         | —               | —           | — | ✅       | —                | —                  | —                  |
| `kotlin/direct`              | ✅        |                 |             | ✅   |          | ✅               |                    |                    |

Native MiniZinc routes start the `minizinc` executable with `posix_spawn`, so they exist on Linux and macOS; Native Windows is marked — because it would need `CreateProcess`, which is not implemented, and iOS forbids starting processes. The Node cell of `chuffed/minizinc-wasm` is marked — because that route runs MiniZinc's browser build.

`kotlin/direct` has an implementation in `commonMain` and unconditional shared conformance tests, executed locally on
JVM Linux, Node and Linux x64 Native; the other cells await CI evidence from the jobs that now include the module. The production implementation is portable; that alone does not prove the remaining platform cells.

LP/MILP support follows route semantics as well as platform reach: Kotlin and Z3 optimize exactly; OR-Tools MIP, direct HiGHS and ojAlgo require explicit `numericTolerance` for real models. These cells describe route coverage, not a promise that every capability was exercised on every platform. See [LP/MILP usage](../how-to/linear-programs.md).

`OjAlgoSpec` verifies the ojAlgo route locally on JVM Linux with JDK 21, including the shared solver,
LP/MILP and convex QP/MIQP contracts. Other JVM platforms await runtime evidence.

`HighsDirectSpec` verifies the JVM C API route on Linux with bundled HiGHS 1.12 and configured HiGHS 1.16,
including QP timeout contracts on both and QP cancellation and closure on 1.16. The bundled macOS Arm64 and
Windows x64 libraries are supported by the loader; runtime coverage on those hosts remains unverified.

## Facades

| Facade                                   | JVM Linux | JVM macOS arm64 | JVM Windows | Node | Chromium |
|------------------------------------------|:---------:|:---------------:|:-----------:|:----:|:--------:|
| Java (`:interop-java`), on the verified JVM routes above | ✅ | ✅     | ✅          | —    | —        |
| Java, `kotlin/direct`                    | ✅        |               |             | —    | —        |
| JavaScript facade tests, `kotlin/direct` | —         | —             | —           | ✅   |          |
| TypeScript (`:interop-js`), `z3/wasm`    | —         | —               | —           | ✅   | ✅       |
| TypeScript, `gecode/minizinc-js-cli`     | —         | —               | —           | ✅   | —        |
| TypeScript, `chuffed/minizinc-wasm`      | —         | —               | —           | — | ✅       |
| Kotlin `:solve-blocking`, `kotlin/direct` (also Linux x64 Native) | ✅ |   |             | —    | —        |
| Java `BlockingStore` (Choco, Z3)         | ✅        | ✅              | ✅          | —    | —        |
| TypeScript `Store`, `z3/wasm`            | —         | —               | —           | ✅   | ✅       |

## Constraint stores

| Store                                    | JVM Linux | JVM macOS arm64 | JVM Windows | Node | Chromium | Native Linux x64 | Native macOS arm64 | Native Windows x64 |
|------------------------------------------|:---------:|:---------------:|:-----------:|:----:|:--------:|:----------------:|:------------------:|:------------------:|
| `ChocoStore` (propagating)               | ✅        | ✅              | ✅          | —    | —        | —                | —                  | —                  |
| `SatisfiabilityStore` over Z3            | ✅        | ✅              | ✅          | ✅   | ✅       | ✅               | ✅                 | ✅                 |

Both run the shared `storeContract` inside the suites listed below (`ChocoSpec`, `Z3Spec`, `Z3JsSpec`, `Z3NativeSpec`).

## Evidence

- **JVM** (Ubuntu, macOS arm64 and Windows, each on JDK 17, 21 and 25): `./gradlew jvmTest`. The suites for
  the direct, OR-Tools and Java-facade routes are unconditional: an unavailable engine fails them. They are
  `Z3Spec`, `CpSatSpec`, `ChocoSpec`, `ScipSpec`, `HighsSpec` and `JavaUsageSpec`.
- **MiniZinc CLI** (`Test · minizinc`: Ubuntu with the pinned MiniZinc 2.10.1 bundle). It runs the JVM five-engine
  suites, the Kotlin/JS Node CLI suite, and the TypeScript checks against the CLI route. These suites only run when
  `MINIZINC_EXECUTABLE` is set, which is why the other jobs prove nothing about MiniZinc.
- **Node** (Ubuntu, Node 22, 24 and 26): `./gradlew jsTest`. It runs `Z3JsSpec` and the TypeScript checks
  (`interop-js/src/test/typescript`), type-checked by `tsc` and executed against the packaged library.
- **Chromium** (`Test · browser`: Ubuntu, Google Chrome headless). It runs the Chuffed and Z3 Wasm Kotest
  suites through Karma and the bundled TypeScript checks, served with cross-origin isolation.
- **Native** (`linuxX64` on Ubuntu, `macosArm64` on macOS, `mingwX64` on Windows). The Z3 C API
  suite loads the Z3 library that CI extracts from the pinned `z3-turnkey`. The build fails unless the suite
  actually ran, rather than only reporting the library as unavailable.

Untested and therefore unclaimed: iOS and Android, Kotlin/Wasm, browsers other than Chromium, Node versions other
than 22, and macOS x64.

## C library

The `:interop-c` shared library is configured for `linuxX64`, `macosArm64` and `mingwX64`. CI compiles and executes its C consumer on Linux and macOS; the Windows job does not run `nativeUsageTest`. Building a Windows release asset is separate from executing a C consumer there.

See [C API](c-api.md), [CI pipeline](ci-pipeline.md) and [Solvers and routes](solvers-and-routes.md). Runtime availability must still be probed on your machine; CI coverage does not install an engine into your application.
