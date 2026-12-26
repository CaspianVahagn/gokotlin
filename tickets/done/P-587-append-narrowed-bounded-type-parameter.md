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
- [x] Golden with the output of JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: a value of `S`, `S?` or `List<S>` that goes where a `T`, `T?` or `List<T>` is expected, `S : T` (also over several parameters), is converted with `rt.Widen`, `rt.WidenOpt` (new) or `rt.WidenList`: arguments of collection functions by the element type of the receiver, casts that the inliner leaves, returns, locals, and the variables of a loop over pairs or map entries.
- Deviations from ticket/spec (+ ADR link): none.
- Findings: ticket P-620 (a `Map<String, S>`, `Iterable<S>`, `Array<S>`, `List<List<S>>` or class with `out`; fails on master too).
- Golden: `type_parameter_bounded_value`.
- Verification: output equal to JVM Kotlin, normal and `--prod`; the same golden, unit and `rt` runs as P-506.
- Docs site: no change needed.
