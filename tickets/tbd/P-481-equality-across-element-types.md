# P-481 · **Silently wrong.** Equality of lists, sets and maps with different static element types

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening; owner rule 2026-12-24: fixed before 0.19.0-alpha) |
| Depends on | P-476 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
`==` of two collections depends on their elements, not on the static element type that the Go slice or map got.

## Evidence (reproduced with 0.18.0-alpha, silently wrong)
- Q1186: `val xs: List<Int?> = listOf(1, 2); val ys: List<Any?> = listOf(1, 2); val zs: List<Any> = listOf(1, 2); val ws: List<Int> = listOf(1, 2)`: `xs == ys`, `ws == xs`, `ws == zs` are false, Kotlin true. The same for maps (`Map<String, Any>` with `Map<String, Int>`), two lists held in an `Any`, nested lists, value classes. `collectionEquals` in `rt/equals.go` compares the Go types first
- Q1185: `class X(val n: Int) { override fun equals(other: Any?) = other is Int && other == n }`, `fun <A, B> eq(a: A, b: B) = a == b`, `eq(X(5), n)` with `n: Int?`: false, Kotlin true (the `equals` gets the box)
- Q1162: `listOf<UByte>(200u).hashCode()` is -25, Kotlin hashes the unsigned value; check that `==` and `hashCode` agree for a `List<UByte>` and a `List<Any>` of the same values

## Scope
- in: `==`, `equals`, `contains`, `indexOf`, keys and values of maps, `assertEquals`, properties of data classes; `hashCode` consistent with it
- in: `Int` 1 and `Long` 1L stay different, as in Kotlin
- in: the typed comparisons of P-472 (`slices.Equal`, `rt.EqualsRef`) stay for equal static types: no cost there (numbers before and after). No new reflection where the types are known; `rt.Equals` of two `any` already reflects
- in: `Any?.hashCode()` (0 for null) is missing in the stdlib, unlike `Any?.toString()` (P-462): add it
- in: `setOf<Any>(..)` stays the diagnostic it is

## Acceptance criteria
- [ ] every case above is a golden (or a row of one) with the output of JVM Kotlin; variants of the same shape probed, new failures fixed here or reported as a finding
- [ ] no Go that does not type-check and no silent difference is left for these shapes; what stays unsupported is a diagnostic with a position
- [ ] the Q rows are closed, `docs/dialect.md` and `CHANGELOG.md` updated
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
