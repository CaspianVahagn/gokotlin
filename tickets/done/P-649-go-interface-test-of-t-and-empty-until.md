# P-649 · **Silently wrong.** `x is NetError` of a `T`; `a until b` with `b` the smallest number

| Field | Value |
|---|---|
| Stage / WP | S3 / S5, after 0.20.0-alpha |
| Depends on | P-409, P-440 |
| Route | major |
| Spec | docs/dialect.md; Q1055, Q1125 |

## Goal
Both give the result of Kotlin.

## Evidence
Run with the released 0.20.0-alpha on 2026-12-26:
- Q1055: `fun <T> isNet(x: T) = x is NetError` with a caught Go error is `false`, `e is NetError` at the call site is `true`.
- Q1125: `val r = 5 until b` with `b == Int.MIN_VALUE` in a variable: `isEmpty()` is `true`, but `first` 5, `last` 9223372036854775807 and `count()` 9223372036854775803. Kotlin: the empty range `1..0`, `count()` 0.

## Acceptance criteria
- [x] Goldens: `T`, `T : Throwable`, `T?`, `as?` and `when`; `until` / `..<` of `Int`, `Long`, `Char` with a variable bound, also in a `for`; normal and `--prod`
- [x] the Go of a loop whose bound cannot be the smallest value does not get longer, or the cost is stated
- [x] Q1055 and Q1125 closed
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
2026-12-26.

**Go interface test.** `InterfaceSites.unwrapsGoError` also takes a value of a type parameter all of whose bounds may hold a GoError (`T`, `T : Any`, `T : Throwable`, `T : Exception`, `T : GoError`, a chain `S : T`), for `is`, `!is`, `as`, `as?`, the smart cast and `when`.

**`until`.** `RangeShapes` keeps the bound of an `until` that may be the least value of its type. Then `first`, `last`, `count()` and the functions that read them are `rt.UntilFirst(a, b)`, `rt.UntilLast(b)`, `rt.UntilLen(a, b, step)`; the reversed loop stands in `if b > a { }`. A constant, a `size`, a `length`, `lastIndex`, small arithmetic of them and a `val` of one cannot be the least value: their Go is the one of before.

- Cost: a plain loop `for (i in a until b)` is unchanged (`for i := a; i < b; i++`). `(a until b).reversed()` with a parameter as `b` has the `if` around it.
- Also fixed (found here, silently wrong before): `(a until b).reversed()` and `(a..b).reversed()` evaluated `b` before `a`.
- Goldens: `go_iface_test_type_parameter` (new; the expected output is written by hand, there is no JVM program with Go interfaces), `range_until_least_value` and `range_reversed_evaluation_order` (new, output of JVM Kotlin); rt: `TestUntil`, `TestRangeIterator`.
- Q1055 and Q1125 closed. No ADR changed.

Verification: together with P-661, see there.
