# P-346 · Nil collections inside collections and from Go callbacks: null vs empty (Q809, Q799)

| Field | Value |
|---|---|
| Stage / WP | post-POC (found in P-340 and P-343) |
| Depends on | P-343 |
| Route | major (rt equality + codegen at the Go boundary) |
| Spec | ADR-0019 and its P-340 / P-343 amendments, docs/dialect.md (null safety) |

## Goal
A nil slice or map is null exactly where Kotlin's static type is nullable and empty where it is non-null, also inside collections and for values Go hands to Kotlin callbacks.

## Scope
- in:
  - Q809 (silently wrong): `listOf(xs).contains(null)` / `indexOf(null)` / `==` of a `List<List<Int>?>` holding a null list gives `false` / `-1`: `rt.ListContains` / `rt.Equals(elem, nil)` sees the nil `[]int` in its `any` as a value. The element type is known statically at the call: compare nil slices / maps as null for a nullable collection element type (as `rt.EqualsNull` does), keep them values for a non-null element type.
  - Q799: nils that Go passes into Kotlin other than as a call result / field / package variable (a parameter of a Kotlin lambda or interface method Go calls, `io.Writer.Write(p)` with nil `p`, elements of `[][]byte` / `map[K][]V`, `json.Unmarshal` into non-null list properties, a `Pair` / `Result` component): non-null Kotlin type → empty where it may reach a nullable place (P-340's `rt.OrEmpty` rule).
- out: struct values (P-332).

## Acceptance criteria
- [ ] goldens `null_collection_elements` (Q809 shapes: `contains`, `indexOf`, `==`, `distinct`, map values) and `go_nil_slice_callbacks` (Q799 shapes), each with the non-null negative case.
- [ ] No extra allocation on the common paths (`.escape` where it applies); golden diffs reviewed.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Q809 from P-343's completion note; Q799 from P-340. Both close here or get a won't-fix entry in CHANGELOG.md.
