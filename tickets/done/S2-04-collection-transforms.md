# S2-04 · Collection transforms (map, filter, flatMap, groupBy, …)

| Field | Value |
|---|---|
| Stage / WP | S2.4 (plan, transforms half) |
| Depends on | S2-03 |
| Route | drone |
| Spec | docs/spec/03-core-language.md#inline-first-stdlib-s2 |

## Goal
Write the collection transform operators as inline Kotlin stdlib functions that compile to plain Go loops.

## Scope
- in: `forEach`, `forEachIndexed`, `map`, `mapIndexed`, `mapNotNull`, `filter`, `filterNot`, `filterNotNull`, `flatMap`, `flatten`, `groupBy`, `associate`, `associateBy`, `associateWith`, `distinct`, `sortedBy`, `sortedByDescending`, `sorted`, `reversed`, `zip`, `chunked`, `windowed`, `take`, `drop`, `plus`, `minus`; Map `mapValues`, `filterKeys`, `filter`
- in: operate on `List`, `Set`, `Map`, arrays where trivial; result type `List`
- in: chained `filter{}.map{}` emits consecutive loops (each stage a loop; no fusion in POC)
- out: aggregates (`fold`, `any`, `sum`, `joinToString`, …) → S2-05; `Sequence`/`asSequence` out of POC (T17); `Pair` results (`zip`, `associate`) need S2-08 / S3-02; `sortedBy` may use `slices.SortFunc` via S2-06 if inline loop impractical

## Deliverables
- `stdlib/src/kotlin/collections/Transforms.kt` (new) – inline operators
- `stdlib/src/kotlin/collections/MapTransforms.kt` (new)
- `tests/golden/collection_transforms.kt` + `.out` + `.go` (new)
- `tests/golden/collection_chain.kt` + `.out` + `.go` (new) – `.go` pins the loop shape
- `tests/golden/collection_groupby.kt` + `.out` (new) – sorted keys for determinism

## Acceptance criteria
- [ ] `xs.filter { it > 0 }.map { it * 2 }` → two `for _, it := range` loops with `append`; spec shape asserted in `collection_chain.go`
- [ ] Generated `.go` contains no call to the inlined stdlib function(s) and no closure for inlined lambdas
- [ ] `map` preallocates (`make([]R, 0, len(xs))`) where the size is known
- [ ] `forEach { }` with `return@forEach` → `continue`-equivalent via S2-01
- [ ] `groupBy` yields `map[K][]V`; output sorted by key in `.out`
- [ ] Empty input yields empty non-nil list printing `[]`
- [ ] `./gradlew goldenTest` green incl. new cases
- [ ] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- reuse: S2-01 inliner; S1-04 for-loop lowering; no new compiler lowering expected
- pitfall: Go unused variable for `forEachIndexed` index when lambda ignores it; use `_`
- pitfall: lambda param named `it` in two chained stages: separate loop scopes keep names legal
- pitfall: aliasing: `take`/`drop` as sub-slices share backing arrays; Kotlin copies; copy by default, record in dialect.md
- pitfall: Go has no generic methods; stdlib operators are extension functions (top-level generics when not inlined)
- pitfall: temps `_t<n>` for intermediate lists must be per Go function
- dialect.md: operator list, copy semantics, map ordering

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: inline Kotlin transforms over `List<T>` in `stdlib/src/kotlin/collections/Transforms.kt` (`forEach`, `forEachIndexed`, `map`, `mapIndexed`, `filter`, `filterNot`, `flatMap`, `flatten`, `groupBy`, `associateBy`, `associateWith`, `distinct`, `sortedBy`, `sortedByDescending`, `sorted` (intrinsic), `reversed`, `take`, `drop`, `plus`, `minus`, `chunked`, `windowed`) and `Map.filterKeys` in `MapTransforms.kt`. Each stage is a plain Go loop; no closure, no call of the inlined function. Helpers: `ensureCapacity` (`slices.Grow`, preallocation), `listWithAppended` (`append`), `copyRange` (`slices.Clone` of a sub-slice), `orderedGreater` / `orderedLess` (Go operators). Docs: `docs/dialect.md#transforms-s2-04`.
- Deviations from ticket/spec (+ ADR link):
  - Preallocation uses `slices.Grow` on the private list, not `make([]R, 0, n)`: a fresh `MutableList` template must start with `&[]T{...}` (ADR-0004), so `make` cannot be a fresh list (Q73).
  - `sortedBy` / `sortedByDescending` are an inline stable insertion sort of the indices (O(n²) moves worst case), not `slices.SortStableFunc`: that needs a comparator closure, which the no-closure criterion forbids. `sorted()` is `slices.Sorted(slices.Values(xs))`.
  - Receivers are `List<T>` only; the ticket's Set, array, `Iterable` receivers are not provided (not needed by the golden cases; a follow-up when a use shows up).
  - Moved out of S2-04 (Scope lines added): `mapNotNull`, `filterNotNull` to S3-09 (nullable results); `zip`, `associate`, `Map.mapValues`, `Map.filter` to S2-08 (`Pair` / `Map.Entry`).
  - `take` / `drop` / `chunked` / `windowed` copy (no sub-slice aliasing, Kotlin semantics). Negative or zero sizes do not throw (Q74).
  - No `sortedWith` / comparators (not in the ticket list).
- Findings / open questions added to docs/open-questions.md: Q71, Q72, Q73, Q74.
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=collection_transforms`, `-Pcase=collection_chain`, `-Pcase=collection_groupby` → PASS (gofmt and vet clean, stdout matches `.out`). The generated `.go` of each was read: no call of a stdlib transform, no closure, `for _, it := range` loops with `append`. Full `goldenTest` at that point: 43 pass; 6 failed on constant folding (`args`, `args_order`, `inline`, `int_overflow`, `primitives`, `scope_fns`) from the concurrent int-const change in `IrToGo` / `IntConstEvaluator` (not this ticket's files); a later `check` run had all 58 passing.
