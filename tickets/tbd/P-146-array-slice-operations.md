# P-146 · `Array` slice operations: `drop`, `take`, `dropLast`, `takeLast`, `slice` (GK-003, Q53)

| Field | Value |
|---|---|
| Stage / WP | S2 stdlib gap, genki findings review 2026-12-10 |
| Depends on | — |
| Route | drone |
| Spec | `stdlib/src/kotlin/Array.kt`, docs/open-questions.md Q53, `docs/research/2026-12-genki-findings-review.md#gk-003` |

## Goal
`args.drop(1)` and the other slice-taking operations compile on `Array<T>` and the primitive arrays, as on JVM Kotlin.

## Scope
- in: `drop`, `take`, `dropLast`, `takeLast`, `slice(IntRange)`, `first()`/`last()`/`firstOrNull()`/`lastOrNull()` where missing, for `Array<T>` and `IntArray`/`LongArray`/`DoubleArray`/`ByteArray`/`CharArray`/`BooleanArray` where the `List` form exists.
- out: the rest of the array API still open under Q53 (new ticket if found).

## Deliverables
- `stdlib/src/kotlin/Array.kt`: inline functions over `asList()` so they reuse the `List` code and fuse
- golden case `array_slice_ops` (incl. `fun main(args: Array<String>) { ... args.drop(1) ... }`)

## Acceptance criteria
- [ ] `args.drop(1)` produces a Go slice expression or loop with no extra copy beyond what `List.drop` makes
- [ ] golden `array_slice_ops` green; `gofmt -l` empty, `go vet` clean
- [ ] `docs/dialect.md` array section lists the new functions; Q53 row updated
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Workaround until then: `args.asList().drop(1)` (`asList()` is a view, no copy), not `toList()`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10
- Status: PARTIAL, `slice(IntRange)` is open (Q493); the ticket stays in `tickets/tbd/`.
- Summary: `stdlib/src/kotlin/Array.kt` (section "slices (P-146, Q53)") adds `first()`, `last()`, `firstOrNull()`, `lastOrNull()`, `drop(n)`, `take(n)`, `dropLast(n)`, `takeLast(n)` for `Array<T>` and the eight primitive arrays, as inline functions over `asList()` that run the `List` code (`List.drop` / `List.take` copy the result, no second copy). Golden `tests/golden/array_slice_ops` (`args.drop(1)` in `fun main(args: Array<String>)` plus the other functions on literal arrays); its generated Go has no leftover stdlib call. `docs/dialect.md` array paragraph, `../gokotlinDocs/src/content/docs/guide/collections.mdx` (one paragraph), Q53 row.
- Deviations from ticket/spec (+ ADR link): `slice(indices: IntRange)` is not declared. A range is no value in gokotlin (the dialect rule on ranges), so `slice(1..2)` cannot compile, and the function body needs `IntRange.first` / `last`, which have no Go mapping. Removed from the change rather than shipped as a declaration that can only fail. Needs a backend decision (Q493). `first(predicate)` / `last(predicate)` / `firstOrNull(predicate)` are not added (not in the ticket's list).
- Findings / open questions added to docs/open-questions.md: Q493 (`slice(IntRange)` blocked by range-as-value; `drop` / `take` / `dropLast` / `takeLast` with a negative count take or drop nothing, as the `List` forms, where Kotlin throws).
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=array_slice_ops` PASS; the golden's Go run through `GOWORK=off go vet` clean and `gofmt -l` empty; full `goldenTest` 373 passed, 0 failed.
