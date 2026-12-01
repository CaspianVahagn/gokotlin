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
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
