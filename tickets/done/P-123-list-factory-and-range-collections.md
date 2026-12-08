# P-123 · `List(n) { }` and collection functions on ranges

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by koktbench (Q479) and DOC-02 (Q435) |
| Depends on | — |
| Route | scout |
| Spec | `docs/dialect.md` "ranges are never objects"; stdlib `inline` first |

## Goal
The common Kotlin idioms for building a list from indices compile to a plain Go loop: `List(n) { i -> }`, `MutableList(n) { }`, and the range forms `(a..b).map { }`, `(a until b).map { }`, `(a..b).toList()`, `(a..b).filter { }`, without making ranges objects.

## Scope
- in: `List(size, init)` / `MutableList(size, init)` as inline stdlib functions; `map`, `toList`, `filter`, `forEach`, `sum` on a range *literal* receiver lowered to a counting loop (the range stays a loop, D-rule unchanged); a clear diagnostic for a range stored in a variable and used as a collection
- out: ranges as first-class values (by design not supported); `withIndex().map { }` (Q435, separate unless trivial)

## Acceptance criteria
- [ ] golden `list_factory_and_range_map` covering each form, output equal to Kotlin JVM
- [ ] generated Go is a `make([]T, 0, n)` + `for` loop, no range object, no leftover calls
- [ ] `docs/dialect.md` and docs site (`guide/`) list the supported forms
- [ ] Q479 resolved, Q435 resolved or narrowed; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-08
- Summary: `List(n) { }` / `MutableList(n) { }` inline functions (CollectionFactories.kt); `map`, `toList`, `filter`, `forEach` (and `sum` for Int/Long) as inline extensions of Int/Long/CharProgression (stdlib/src/kotlin/ranges/RangeCollections.kt) whose body is `for (i in this)`; ReturnableBlocks substitutes a range expression argument read once into the inlined body, so ForLoopsLowering sees the range literal; ForLoopsLowering is silent for the stdlib bodies and reports a range kept in a variable (`for loop over kotlin.ranges.IntRange: a range kept in a variable ...`). Goldens list_factory_and_range_map, range_variable_collection_unsupported. `map` / `toList` preallocate: a marker `progressionCount(range)` is lowered by ForLoopsLowering to a constant or `rt.RangeLen(first, last, step)` (ReturnableBlocks lets the callee read the range twice and spills impure bounds to temporaries, so they are evaluated once), giving `make([]T, 0, n)`; `filter` has no hint. Q479 resolved, Q435 narrowed.
- Deviations from ticket/spec (+ ADR link): `withIndex().map { }` (Q435) not done; Char ranges have no capacity hint.
- Findings / open questions added to docs/open-questions.md: none new
- Verification: `./gradlew build goldenTest` (all golden cases green), `./gradlew check`, `(cd rt && go vet ./... && go test ./...)`
