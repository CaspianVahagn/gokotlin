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
- [ ] Goldens: `T`, `T : Throwable`, `T?`, `as?` and `when`; `until` / `..<` of `Int`, `Long`, `Char` with a variable bound, also in a `for`; normal and `--prod`
- [ ] the Go of a loop whose bound cannot be the smallest value does not get longer, or the cost is stated
- [ ] Q1055 and Q1125 closed
- [ ] Definition of Done (CLAUDE.md) satisfied
