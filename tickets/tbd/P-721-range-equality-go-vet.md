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
- [ ] Golden; `go vet` clean
- [ ] Definition of Done (CLAUDE.md) satisfied
