# P-587 · `xs += b` with a narrowed `b: S?` and `S : T` is Go that does not compile

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening), 0.20.0-alpha |
| Depends on | P-583 |
| Route | scout |
| Spec | ADR-0021 |

## Goal
A value of a type parameter `S : T`, held as an `S?`, goes into a `MutableList<T>`.

## Evidence (reproduced in lane C, 2026-12-25)
`fun <T : Any, S : T> add(xs: MutableList<T>, b: S?) { if (b != null) xs += b }`: `cannot use b.Value() (value of type S constrained by any) as T value in argument to append`. With a non-null `b: S` it compiles. Kotlin infers `S` for the `T` of `plusAssign` (`MutableCollection<in T>`), so the
operand is not converted to the element type of the list. Found by P-583.

## Scope
- in: `+=`, `add`, `add(i, x)`, `xs[i] = x`, `m[k] = x`, `addAll` with such a value
- in: `fun <T, S : T> up(b: S?): T? = b`: `cannot use b (variable of struct type rt.Opt[S]) as rt.Opt[T] value in return statement` (the `rt.Opt` of another type parameter)

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
