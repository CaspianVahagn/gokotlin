# P-672 · `arr.iterator()`, `arr.withIndex()` as a value and `xs?.indices` are refused

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; Q1421 |

## Goal
Each of these compiles and gives the result of Kotlin.

## Evidence
`val it = arr.iterator()` of an `Array<String>`: `unsupported: call to kotlin.Array.iterator`; `val w = arr.withIndex()`: `call of kotlin.withIndex: a function without a body` (the `for` loop over it works); `xs?.indices` of a `List<String>?` or `Array<String>?`: `unsupported: type kotlin.ranges.IntRange?`. Found by P-680. Review of P-680: `isNullOrEmpty()` of an `Array<T>?` does not exist in the stdlib (`Unresolved reference`); compare the other `Array` functions of Kotlin with a nullable receiver (`orEmpty`, `contentToString`, `contentEquals`).

## Acceptance criteria
- `xs?.indices`: split into P-673 (ranges are no Go values, P-440).
- [x] Goldens with the output of JVM Kotlin, normal and `--prod`
- [x] Q1421 closed
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-26
- Summary: `arr.iterator()` / `arr.withIndex()` as values (`IrToGo`), the primitive arrays give `Iterator<E>`; the functions of Kotlin with a nullable array receiver in the stdlib, and `contentDeep*`. Golden `array_views_and_nullable_receivers`.
- Review fix: the implicit cast of a non-null array (`a.isNullOrEmpty()`); the nullable overloads use `rt` functions that take `any` (`ToStringNull`, `HashCodeNull`, `EqualsNulls`), so a nil array and the literal `null` are null; arrays inside stay identity for `contentEquals` (P-481).
- Deviations: `xs?.indices` is P-673.
- Findings / open questions: Q1421 closed; Q1422 (P-673), Q1423 (P-674).
- Verification: see the scout report; the programs of the goldens print what JVM Kotlin prints, built normally and with `--prod`.

