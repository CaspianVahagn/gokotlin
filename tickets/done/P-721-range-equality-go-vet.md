# P-721 · `r == a..b` of a local range is Go that `go vet` rejects (`redundant and`)

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md (ranges) |

## Goal
The Go of the comparison of two ranges is `go vet` clean.

## Evidence
Found by P-714, 2026-12-27, also with equal types at the released compiler:

```kotlin
fun f(n: Int) { val r = 1..n; println(r == 1..n) }
```

The Go is `fmt.Println(1 > n && 1 > n || n == n)` (with the first test for "both empty" twice the same): vet says `redundant and: 1 > n && 1 > n`. The output is right.

## Scope
- in: `RangeValueLowering`: the equality of two ranges whose bounds are the same expressions

## Acceptance criteria
- [x] Golden; `go vet` clean
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `RangeValueLowering.equality`: two bounds that are the same expression (constants, reads, arithmetic) compare as `true`, the same operand of `&&` is written once, and `x == 1 && x == 2` (`(x..x) == (1..2)`, `vet`: `suspect and`) is `false`. So ranges over the same bounds are `true`. Bounds with effects are in temporaries of their own per side, so they run once each, in order; `s == s` of a `val` with such bounds is `true`.
- Deviations from ticket/spec: none. `==` of `UInt` / `ULong` ranges stays the existing diagnostic (P-440).
- Findings / open questions added to docs/open-questions.md: none
- Verification: probes against JVM Kotlin, normal and `--prod`; golden `range_equality_same_bounds`.
