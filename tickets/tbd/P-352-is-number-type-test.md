# P-352 · `is Number` (and `as Number`) on `Any` is unsupported

| Field | Value |
|---|---|
| Stage / WP | post-POC (found in P-351) |
| Depends on | — |
| Route | major (type tests / casts) |
| Spec | docs/dialect.md (casts, numbers), S3-08 |

## Goal
`when (x) { is Number -> x.toDouble() }` and `if (x is Number)` on an `Any` compile, as in Kotlin.

## Scope
- in: `is Number` / `!is Number` / `as Number` / `as? Number` with an `Any` / `Any?` / type-parameter operand: a Go type switch case over the Go types Kotlin's numbers map to (`int`, `int64`, `int16`, `int8`, `float64`, `float32`, and the boxes/unsigned forms where they are `Number` in Kotlin; `Char` is not a `Number`), and `Number`'s members on the narrowed value (`toInt()`, `toLong()`, `toDouble()`, ...). Today: "unsupported: type kotlin.Number".
- out: `Number` as a declared parameter / property type of user code if that needs a Go interface (report and ticket separately if so).

## Acceptance criteria
- [ ] golden `is_number_type_test` (new): every numeric type, `Char` and `String` negatives, a type-switch branch next to other branches, `as?`, the members on the smart-cast value.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Found while writing golden `when_is_var_subject_assign` (P-351 completion note, "Noticed").
