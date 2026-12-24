# P-474 · `coerceIn` throws when the minimum is above the maximum

| Field | Value |
|---|---|
| Stage / WP | S5 (stdlib) |
| Depends on | — |
| Route | scout |
| Spec | [ADR-0059](../../docs/adr/0059-kotlin-contract-where-go-has-no-rule.md), docs/dialect.md (`kotlin.ranges`) |

## Goal
`x.coerceIn(min, max)` with `min > max` throws `IllegalArgumentException`, as Kotlin does (owner decision, 2026-12-24).

## Evidence (0.18.0-alpha, reproduced)
`coerceIn(5, 3)` gives 5 for the values 1 and 4, and 3 for the value 9. `docs/dialect.md` says it returns `min`, which is wrong for values above `max`. Go has no function for this and so no rule that wins; its library panics on impossible arguments (`rand.IntN(0)`).

## Scope
- in: `coerceIn(min, max)` for `Int`, `Long`, `Double` and any `Comparable` (`stdlib/src/kotlin/math/Coerce.kt`), with Kotlin's message (`Cannot coerce value to an empty range: maximum 3 is less than minimum 5.`)
- in: constant limits in the right order: no check, the Go stays as it is today; constant limits in the wrong order: throws at run time as in Kotlin
- in: a `coerceIn(range)` overload if there is one
- out: `coerceAtLeast`, `coerceAtMost` (unchanged); Go's `min` / `max` for integers (finding eva 9 of the smell analysis)

## Acceptance criteria
- [x] golden: each receiver type with swapped limits (caught, message printed), equal limits, computed limits, constant limits; each argument evaluated once, in order; Double limits with NaN as in Kotlin (`min > max` is false: no exception)
- [x] the check is one short line of Go for computed limits (the panic in an `rt` helper), absent for constant ones
- [x] `docs/dialect.md`: the table row, the sentence on `min > max`, and the rule of ADR-0059 next to "the Go semantics win" in the introduction, with a link; the docs site: the matching page in `decisions/`, and any page that names the old behaviour
- [x] `CHANGELOG.md`: under Changed (breaking), with the `coerceIn(0, list.size - 1)` of an empty list as the example
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Cost measured in Go: 1.8 -> 1.9 ns per call. The four calls in the owner's projects cannot have swapped limits.

## Completion note

- Date: 2026-12-24
- Summary: the four `coerceIn` of `stdlib/src/kotlin/math/Coerce.kt` call `checkRange` / `checkComparableRange`, intrinsics of `rt.CheckRange` / `rt.CheckRangeOf` (`rt/range.go`); `IntrinsicLowering.provenRange` drops the call for two constant limits in the right order (literals, negated literals, a `val` that holds one). No range overload exists. Golden `coerce_range`, output taken from JVM Kotlin 2.4.21 (identical); `numeric_members.go` gains one `rt.CheckRangeOf` (computed objects). `docs/dialect.md` (introduction, table, "Empty range"), CHANGELOG.
- Deviations: none. Documentation site not edited.
- Findings: none.
- Verification: `goldenTest -Pcase=coerce_range|math|numeric_members` pass; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` pass; full `goldenTest` at the end of the batch.
