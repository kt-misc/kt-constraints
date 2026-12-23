# Use exact reals and bit-vectors

## Preserve decimal input exactly

Use `Rational.parse` for decimal or fraction text, `JavaNumbers.rational(BigDecimal)` from
Java, and `real("...")` or `rational(p, q)` from TypeScript. Number literals are exact too: Kotlin and Java
`Double` and `Float` arguments, `Rational.of(0.1)`, C `realConstantOf(0.1)` and TypeScript `real(0.1)` denote the
decimal they are written as, here exactly `1/10`, not the nearest binary fraction. Computed doubles carry their
rounding error into that decimal, so pass text or fractions for values that are not literals. Select a route
supporting exact real arithmetic, such as Z3.

The Kotlin examples are complete helper functions. Call a `suspend` helper from a coroutine or another
suspending function. The shown imports also cover later Kotlin helpers on this page.

=== "Kotlin"

    ```kotlin
    --8<-- "solve-auto/src/jvmTest/kotlin/io/github/gciatto/ktconstraints/solve/auto/examples/howto/SolverTasks.kt:imports"

    --8<-- "solve-auto/src/jvmTest/kotlin/io/github/gciatto/ktconstraints/solve/auto/examples/howto/SolverTasks.kt:real"
    ```

=== "Java"

    ```java
    --8<-- "interop-java/src/test/java/io/github/gciatto/ktconstraints/interop/examples/howto/SolverTasks.java:real"
    ```

=== "TypeScript"

    ```typescript
    --8<-- "interop-js/src/test/typescript/examples/howto-real.mts:real"
    ```

The Kotlin and TypeScript examples use numeric literals; the Java example converts `java.math.BigDecimal` input.
Java's `check` helper throws on failure.
TypeScript imports `ModelBuilder`, `real` and `loadZ3` from the
[installed package](install.md), and runs the snippet inside a solver lifetime with both
solver and backend closed in `finally`. TypeScript real values return as exact rational text.

Kotlin and Java mix integer and real expressions directly: `x + y` and `x.plus(y)` read the integer
expression `x` as a real when `y` is real, the same as `x.asRealExpr() + y`. C (`toReal`) and TypeScript
(`toReal()` or `asRealExpression(...)`) convert explicitly, because JavaScript numbers cannot tell integers from reals. Multiply real
expressions by rational constants, or by each other (`x * y`, `x.square()`): products are exact, but backends that
handle only linear real arithmetic reject them. Real variables are unbounded; add inequalities when you need bounds.
Objectives may be integer or real expressions; see [solve LP and MILP models](linear-programs.md).

## Model fixed-width wrapping arithmetic

Use a bit-vector when overflow is part of the model. Declare a positive width and use
same-width operands. This JVM example uses explicit core nodes with Z3 to solve
`x + 1 = 0` modulo 256:

```kotlin
--8<-- "solve-auto/src/jvmTest/kotlin/io/github/gciatto/ktconstraints/solve/auto/examples/howto/SolverTasks.kt:bits"
```

Import `BitVecLiteral` from `core.bitvector` and the operation types from
`core.bitvector.operation` under `io.github.gciatto.ktconstraints`.
The returned value is the unsigned integer 255. Signed and unsigned comparisons are
separate relations; choose one explicitly. `BitVecToInt` can interpret a bit-vector as a
signed or unsigned integer. Literals must fit their width; arithmetic wraps modulo
`2^width` rather than silently changing the integer sort's semantics.

Java can construct these same core nodes through their constructors. TypeScript and C
currently do not expose bit-vector expressions. For JVM/JS/Native Kotlin, use the
appropriate Z3 route; see [platform routes](../reference/platform-availability.md).

## Keep mathematical integers separate

`IntLiteral` accepts exact decimal text and kt-math `BigInteger`; Kotlin integer expressions
use arbitrary-precision values. A backend may impose a finite supported range and reject
larger values. Use `Assignment.valueOf` for the exact result; Java `intValueOf` and
`longValueOf` throw on overflow instead of truncating. See the
[modelling reference](../reference/modelling-language.md) for numeric sorts and operations.
