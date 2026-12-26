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
- [ ] Goldens with the output of JVM Kotlin, normal and `--prod`
- [ ] Q1421 closed
- [ ] Definition of Done (CLAUDE.md) satisfied
