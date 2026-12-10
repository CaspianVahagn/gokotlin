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
- Status: done. `first/last/firstOrNull/lastOrNull/drop/take/dropLast/takeLast` (first part, golden `array_slice_ops`) and `slice(IntRange)` (second part, Q493).
- Summary: first part: `stdlib/src/kotlin/Array.kt` section "slices (P-146, Q53)" over `asList()`, `args.drop(1)` is the `List.drop` copy and nothing more. Second part: `slice(indices: IntRange): List<T>` for `Array<T>` and the eight primitive arrays are body-less `@GoIntrinsic` declarations; `IrToGo.call` (next to the P-06 `asSequence` case) reads the two bounds of a range written at the call with `simpleRange` (`a..b`, `a until b`, `a..<b`) and emits `rt.SliceRange(a, first, last)` / `rt.SliceRangeUntil(a, first, to)` (new in `rt/arrays.go`, with a test): a new slice (clone), an empty range (`2..1`) gives an empty list, a bound outside the array a Go slice-bounds panic (Kotlin throws, as `copyOfRange`). Arguments are evaluated in Go call order (receiver, first, last), which is Kotlin's. A range that is not a literal at the call (`val r = 0..1; a.slice(r)`) is a `GoktDiagnostic` (`.kt:line:col`). Chosen over the IR fold of `IntRange.first/last` after inlining: no new lowering, the dialect rule "ranges are never objects" is unchanged (no ADR); the cost is that only `slice` takes a range argument, other inline functions with a range parameter stay unsupported.
- Deviations from ticket/spec (+ ADR link): `List.slice(IntRange)` not added (a `MutableList` can be a `*[]T`, ADR-0004; out of the ticket's `Array` scope). No ADR.
- Findings / open questions: Q493 resolved, Q53 row updated. Docs: `docs/dialect.md` (array paragraph, ranges "Differences"), `../gokotlinDocs/.../guide/collections.mdx`, docs site republished.
- Verification: `./gradlew goldenTest -Pcase=array_slice_ops` PASS (extended with `slice(1..2)`, `0 until n`, `1..<3`, empty range, `0..-1`, `ByteArray`); new golden `array_slice_range_unsupported` (diagnostic) PASS; `cd rt && go vet && go test ./...` ok; `gofmt -l` empty; `./gradlew build` and full `goldenTest` see the scout report.
