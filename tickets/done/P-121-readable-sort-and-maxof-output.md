# P-121 · Readable, fast Go for `sortedBy` / `sortedWith` / `maxOfOrNull`

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by P-118 (generated launcher Go) and P-114 (Q473) |
| Depends on | P-114 |
| Route | scout |
| Spec | CLAUDE.md DoD 3 (readable output); stdlib `inline` first, `@GoIntrinsic` when a direct Go mapping is clearly better |

## Goal
`sortedWith(...)` / `sortedBy { }` generate a call of Go's stable sort (`slices.SortStableFunc` on a clone) instead of a ~35-line inline insertion sort, and `maxOfOrNull` / `minOfOrNull` generate a short loop without a `*int` detour.

## Scope
- in: Q473 (insertion sort, O(n²)); `sortedWith`, `sortedBy`, `sortedByDescending`, `sorted` as `slices.SortStableFunc` / `slices.Sort` over a clone (stable, Kotlin semantics: the receiver unchanged); `maxOfOrNull` / `minOfOrNull` readable; goldens re-blessed where intended; `launcherSync` (the launcher's `Tasks.go` shrinks)
- out: other collection functions

## Acceptance criteria
- [x] goldens for stability and "receiver unchanged" stay green; generated Go of `stdlib_collection_gaps` uses `slices.SortStableFunc`
- [x] `gokt/Tasks.go` has no inline insertion sort after `launcherSync`; `launcherCheck` green
- [x] Q473 resolved; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-08
- Summary: `sortedWith` / `sortedBy` / `sortedByDescending` clone the list (`slices.Clone`) and sort the clone with `slices.SortStableFunc` through two stdlib-internal `@GoIntrinsic`s (`cloneForSort`, `sortStableInPlace`); the key functions compare with `<` / `>` (Kotlin order, `rt.Compare` for non-ordered keys). `maxOfOrNull` (Int/Long/Double) is an `if`/`else` expression over the loop instead of a `var result: T? = null` assigned later. `sorted()` / `sortedDescending()` were already `rt` helpers and are unchanged. Goldens re-blessed: stdlib_collection_gaps, collection_transforms, generics_stdlib, map_data_class_keys, map_iteration_api; `gokt/Tasks.go` regenerated (no insertion sort). dialect.md updated; no docs-site page mentioned the insertion sort. `minOfOrNull` does not exist in the stdlib (out of scope).
- Deviations from ticket/spec (+ ADR link): none. `maxOfOrNull` still allocates one `rt.Ptr` for the `Int?` result (the representation of `Int?`, ADR-0019).
- Findings / open questions added to docs/open-questions.md: Q473 resolved.
- Verification: `goldenTest` (all green after re-bless), `launcherSync`, `launcherCheck`, `check`.
