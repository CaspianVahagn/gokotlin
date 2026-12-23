# P-455 · **Silently wrong.** The value of `getOrPut` on a nil Go map field: the entry goes into a map that nobody has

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
- [x] Golden or e2e case: `getOrPut` as a value on a nil Go map field panics as `e.str["a"] = "x"` does; on a non-nil one nothing changes.
- [x] No other golden loses an `rt.OrEmptyMap` that it needs. Definition of Done (CLAUDE.md) satisfied.

## Notes
- `codegen/GoNilReads.kt` (`harmless`, `argument`): the local `val` of the inlined receiver is not harmless there.

## Completion note (2026-12-23)
`getOrPut` as a value made the inlined receiver `rt.OrEmptyMap(s.M)` because its last read (`gokotlin.internal.getOrZero`) was not known to be harmless. `codegen/GoNilReads.kt` now never replaces a map or set that may be inserted into (`insertedInto`: `set`, `put`, `putAll`, `add`, `addAll` of `MutableMap` / `MutableSet`, followed through locals, inlined calls such as `apply` / `also` / `getOrPut` / `putIfAbsent`, and parameters of functions of the program), for Go reads, callback parameters on entry and destructured results.

- Review fix (2026-12-23): the first version kept the Go map nil for all its reads, so `val q: Map<K, V>? = m` became `null`. The write target now stays Go's map while each read that goes to a nullable place is converted at that read (`convert`). A nullable local or parameter that is both given such a map and written through cannot be either, and is reported (`writeThroughNullable`): once an empty map is substituted, the write cannot be detected at run time, and keeping nil would make the value `null`. Reads of an element (`m[k]`) no longer make the map non-nil.
- Deviations: a write through a nullable property, a nullable function result or a parameter of an open / interface member still goes into the new map when the Go map is nil (as before this ticket; Q1128).
- Tests: goldens `go_nil_map_write`, `go_nil_map_write_unsupported` (new), `collections_map_set`, `go_map_struct_fields_unsupported`. Goldens `go_nil_slice_into_nullable`, `go_nil_slice_callbacks`, `null_collection_elements` and e2e `go_map_struct_fields`, `go_result_conversions` unchanged and green. The full gate is pending (sentinel).
- Demo workaround sites: none.
- Docs site: no edit needed beyond the dialect.md rule.
