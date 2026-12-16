# P-344 · Codegen from goktmark GM-07: `ArrayList` field as `[]T`, plain type assertion after `is`, `maxOf` as Go `max` (MK-33)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark GM-07 suggestions, `~/development/gokotlin/goktmark/docs/handoff/GM-07.md`) |
| Depends on | — |
| Route | major (codegen) |
| Spec | docs/dialect.md (collections, casts), plan §3 |

## Goal
Three codegen patterns that goktmark hit after GM-07 produce the Go a Go programmer would write.

## Scope
- in:
  - An `ArrayList` / `MutableList` property of a final class that is never reassigned (a `val`, never passed out as `MutableList` identity) is a `[]T` field in the owning struct instead of `*[]T` (one allocation instead of two). Must keep Kotlin identity semantics wherever the list object escapes (`val l = obj.items; l.add(x)` must still be seen through `obj.items`): the rule must be proven safe from IR, or the ticket reports why it is not and stops at a measurement.
  - After `if (x is T)` / `when (x) { is T -> }` the smart-cast use is a plain Go type assertion (`x.(T)` / a comma-ok switch) instead of `rt.As` with a name string, where the cast cannot fail.
  - MK-33: `maxOf(a, b)` / `minOf(a, b)` on `Int`, `Long`, `Double` (NaN rules!) compile to Go's builtin `max` / `min` where the semantics match (Double: Kotlin `maxOf` with NaN returns NaN, Go `max` too; -0.0 vs 0.0: check).
- out: struct values (P-332), zero-copy bytes (P-333), exported names of `internal` declarations (D22, ADR-0030: by design).

## Acceptance criteria
- [ ] goldens `list_field_slice`, `smart_cast_type_assertion`, `maxof_builtin` (new); affected goldens reviewed.
- [ ] goktmark: the MK-33 site in `text/Value.kt` can use `maxOf`; allocs/op of `_data.md` measured by the sentinel after a release.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
GM-07 ranks these 4 (`ArrayList` field), 7 (type assertion) and 8 (MK-33) of its suggestions; 1-2 belong to P-332, 3 and 5 to P-333.
