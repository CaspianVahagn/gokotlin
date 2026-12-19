# P-416 · Text of null collections inside generic values and of nil Go elements (Q1020, Q1021)

| Field | Value |
|---|---|
| Stage / WP | pre-beta (open-questions decisions, owner 2026-12-19) |
| Depends on | P-405 |
| Route | major |
| Spec | rt/nulls.go (P-346, P-405 masks); docs/dialect.md (Nullable collections inside collections) |

## Goal
`"$x"` / `toString()` / `println` of a null collection inside a `T` prints `null` (not `[]`), and a nil element of a non-null `List<List<String>>` from Go prints `[]` (not `null`): text agrees with equality (silently wrong today, text only).

## Scope
- in: a `rt.ToStringNulls(v, mask)` (or the text path of the existing `Nulls` masks) used wherever the static type supplies a mask (P-346 bits; `NullsAll` for a `T` that may be a collection, as P-405); string templates, `toString()`, `println`, `joinToString` of such values, data-class `toString` of such fields.
- out: Go collections other than the P-346 shapes (Q821 stays).

## Solution (decided with the owner 2026-12-19)
Mirror P-405: equality already takes the mask; give `rt.ToString` the same mask parameter where the backend knows it, fast path when no bits are set.

## Acceptance criteria
- [ ] golden `generic_null_collection_text`: the P-405 cases printed (`fun <T> show(t: T) = "$t"` with `null as List<Int>?` prints `null`), a data class `Box<T>` toString, and a Go-produced `[][]string` with a nil element printing `[]`
- [ ] rt table tests; goktmark parity 0 differences
- [ ] Q1020, Q1021 closed
- [ ] Definition of Done (CLAUDE.md) satisfied
