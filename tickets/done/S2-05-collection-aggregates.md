# S2-05 · Collection aggregates (fold, any, first, joinToString, sum, …)

| Field | Value |
|---|---|
| Stage / WP | S2.4 (plan, aggregates half) |
| Depends on | S2-03 |
| Route | drone |
| Spec | docs/spec/03-core-language.md#inline-first-stdlib-s2 |

## Goal
Provide inline aggregate/search operators that reduce collections to a single value as plain Go loops.

## Scope
- in: `fold`, `reduce`, `sum`, `sumOf`, `count`, `min`/`max`/`minOrNull`/`maxOrNull`, `minBy`/`maxBy`, `any`, `all`, `none`, `first`/`firstOrNull`, `last`/`lastOrNull`, `find`, `indexOf`, `joinToString` (separator, prefix, postfix, transform)
- in: early-exit forms (`any`, `first`, `find`) emit `break`/early assignment, not full scans
- in: empty-collection behaviour (`first` throws `NoSuchElementException` via S4-01 type; `reduce` on empty throws)
- out: nullable result plumbing (`firstOrNull` returning `T?`, `*T`) → S3-09 for primitives; until then reference/pointer-typed cases only and primitive cases marked pending in golden
- out: `Sequence` terminal ops (T17); `average` on `Int` returns `Double` (include); string `joinToString` helper is stdlib only, `strings.Join` mapping via S2-06 optional

## Deliverables
- `stdlib/src/kotlin/collections/Aggregates.kt` (new)
- `stdlib/src/kotlin/collections/Join.kt` (new) – `joinToString` using `buildString` pattern (S2-07 builder)
- `tests/golden/collection_aggregates.kt` + `.out` + `.go` (new)
- `tests/golden/collection_search.kt` + `.out` + `.go` (new) – asserts early `break`
- `tests/golden/collection_empty.kt` + `.out` (+ `.panic` if wired by S4) (new)

## Acceptance criteria
- [ ] `xs.fold(0) { acc, x -> acc + x }` → `acc := 0; for _, x := range xs { acc = acc + x }`
- [ ] `xs.any { it > 3 }` → loop with `_t1 = true; break`; no function call
- [ ] Generated `.go` contains no call to the inlined stdlib function(s) and no closure for inlined lambdas
- [ ] `xs.sum()` for `Int`, `Long`, `Double` typed correctly
- [ ] `xs.joinToString(", ")` yields `1, 2, 3` and no helper call remains (inlined builder)
- [ ] `emptyList<Int>().first()` panics with a Kotlin exception once S4-01 exists; before, case commented and tracked
- [ ] `./gradlew goldenTest` green incl. new cases
- [ ] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- reuse: S2-01 inliner, S1-02 temporaries for results; `min`/`max` initial-value pitfall for empty
- pitfall: Go unused variable for unused `acc` seeds; lambda results discarded
- pitfall: `Double` `min`/`max` NaN ordering differs; document
- pitfall: `sum` of `Int` is 64-bit (D1)
- pitfall: Go has no generic methods; do not model as methods on a collection struct
- dialect.md: operator list, empty-collection behaviour, early exit

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: inline Kotlin aggregates in `stdlib/src/kotlin/collections/Aggregates.kt` (`fold`, `reduce`, `any`/`all`/`none` with and without predicate, `count`, `first`/`last` (also with predicate), `indexOfFirst`, `min`/`max`, `minBy`/`maxBy`, `sum` (Int, Long, Double), `average` (Int, Long, Double), `sumOf` (Int selector)) and `joinToString` in `Join.kt` (separator, prefix, postfix; `transform` overload). Early exits are `break`s. The empty-collection cases call the bodyless intrinsic `panicEmptyCollection` (Go `panic` with Kotlin's message). Docs: `docs/dialect.md#aggregates-and-search-s2-05`.
- Deviations from ticket/spec (+ ADR link):
  - `sumOf` only for an `Int` selector: the `Long` and `Double` overloads are ambiguous in the frontend, even with `kotlin.internal.OverloadResolutionByLambdaReturnType` (tried twice; the annotation was removed again). Q78.
  - `firstOrNull`, `lastOrNull`, `find`, `minOrNull`, `maxOrNull`, `minByOrNull`, `maxByOrNull`, `reduceOrNull` are not written: nullable results. Moved to S3-09 (Scope line added).
  - `joinToString` builds with `+` (a `strings.Builder` `buildString` is S2-07, not done); the `transform` parameter is a separate overload instead of a nullable default.
  - `min`/`max` (and `minBy`/`maxBy`) of `Double` do not follow Kotlin's NaN ordering (documented in dialect.md).
  - `indexOf` is the S2-03 intrinsic (`slices.Index`), not rewritten here.
  - Element types of `min`/`max`/`minBy`/`maxBy` must be Go ordered types (`orderedLess`/`orderedGreater` intrinsics, see Q71).
- Findings / open questions added to docs/open-questions.md: Q78 (sumOf overload resolution). Empty-collection exceptions are a Go `panic` for now: for S4-02, replace `panicEmptyCollection(...)` with `NoSuchElementException` (`first`, `last`, `min`, `max`, `minBy`, `maxBy`, predicate forms) and `UnsupportedOperationException` (`reduce`). The golden `collection_empty` case with its `.panic` file asserts the Go panic and must be updated with it.
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=collection_aggregates`, `-Pcase=collection_search`, `-Pcase=collection_empty`, `-Pcase=collection_sumof` → PASS (gofmt and vet clean, stdout matches `.out`, `.panic` matched). `.go` read: plain loops, `break` on the early exits (`collection_search.go`), no call of a stdlib aggregate, no closure.
