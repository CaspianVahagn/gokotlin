# P-453 · **Silently wrong.** The value of `getOrPut` on a nil Go map field: the entry goes into a map that nobody has

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening, found in P-452, 2026-12-23) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (Runtime errors, "a nil map write"), docs/adr/0019-nullable-collections.md (P-340 amendment) |

## Goal
A write to a nil Go map field panics, or reaches Go, also through the value of `getOrPut`.

## Scope
- in: `val r = e.str.getOrPut("a") { "x" }` on a nil Go field `Str map[string]string` (also `map[string]*Opt`) is `_t1 := rt.OrEmptyMap(e.Str); if _, ok := _t1["a"]; !ok { _t1["a"] = "x" }; r := _t1["a"]`: the entry goes into the new map of `rt.OrEmptyMap`, `e.str.size` stays 0, no message. `e.str["a"] = "x"`, `putIfAbsent` and `getOrPut` as a statement panic with `assignment to entry in nil map` (the documented rule), so the four differ.
- Look for the same with other inlined functions that write through their receiver (`GoNilReads` makes the read non-nil because the value `_t1["a"]` may reach a nullable place; a map that is written through must keep the Go map).
- out: a field `map[K]Struct` (P-452: always the Go map itself).

## Acceptance criteria
- [ ] Golden or e2e case: `getOrPut` as a value on a nil Go map field panics as `e.str["a"] = "x"` does; on a non-nil one nothing changes.
- [ ] No other golden loses an `rt.OrEmptyMap` that it needs. Definition of Done (CLAUDE.md) satisfied.

## Notes
- `codegen/GoNilReads.kt` (`harmless`, `argument`): the local `val` of the inlined receiver is not harmless there.
