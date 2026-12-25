# P-583 · `a > b` with a `T?` that a null test narrowed is Go that does not compile

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening), 0.20.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | ADR-0021 |

## Goal
`fun <T : Comparable<T>> gt(a: T, b: T?): Boolean = b != null && a > b` compiles.

## Evidence (reproduced in lane C, 2026-12-25)
`in call to rt.Compare, type rt.Opt[T] of b does not match inferred type T for T` (an internal error of `gokt`). The IR has no cast node for the smart cast: the argument of `Comparable.compareTo` is the read of the `T?` itself (`IrToGo.compareCall`). `b < a` works. Found by P-550, also before it.

## Scope
- in: both operands of `<`, `<=`, `>`, `>=` and `compareTo` whose type is `T?` where Kotlin has narrowed it: the value of the `rt.Opt`
- in: the same read as the argument of other members of a generic supertype

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin: a parameter, a `val`, the maximum of a list with `var m: T? = null`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
