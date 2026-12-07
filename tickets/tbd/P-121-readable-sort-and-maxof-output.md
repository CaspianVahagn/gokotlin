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
- [ ] goldens for stability and "receiver unchanged" stay green; generated Go of `stdlib_collection_gaps` uses `slices.SortStableFunc`
- [ ] `gokt/Tasks.go` has no inline insertion sort after `launcherSync`; `launcherCheck` green
- [ ] Q473 resolved; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
