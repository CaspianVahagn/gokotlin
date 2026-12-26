# P-663 · `a is Double` in an inline function whose `T` is a primitive

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | P-650 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
A type test of a type parameter that the inliner replaced with a primitive is decided at compile time, and the branch it rules out is gone.

## Evidence
Found by P-650, 2026-12-26.
- `inline fun <T> kind(a: T) = if (a is Double) a + 1.0 else 0.0; kind(3)` is `unsupported: implicit cast from kotlin.Int to kotlin.Double`; the JVM prints `0.0`.
- `inline fun <T> both(a: T, b: T) = a is Double && b is Double; both(1.0, 2.0)` is `true && true` in Go, which `go vet` reports (`redundant and`). The output is right.

Review of P-650: `inline fun <T> eq(a: T, b: T) = a == b` with `eq<Any>(1.0, 1)` is `unsupported: operator EQEQ on kotlin.Double, kotlin.Int` (also in 0.20.0-alpha; `false` on the JVM): two different primitives that meet in an inlined body.

Also: `inline fun f(o: Any) = o === S` with another object `T` (`f(T)`) is Go that does not type-check (`invalid operation: T() == S() (mismatched types *t and *s)`); the answer is `false`.

## Acceptance criteria
- [ ] A golden with the output of JVM Kotlin: `is`, `!is`, `when`, `&&` / `||` with a `T` that is an `Int`, a `Double`, a `String` and an `Any`
- [ ] No literal condition is left in the Go; an operand with an effect is still evaluated
- [ ] Definition of Done (CLAUDE.md) satisfied
