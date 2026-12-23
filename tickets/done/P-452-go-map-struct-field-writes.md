# P-452 · **Silently wrong.** Writes to a Go field of type `map[K]Struct` go to a copy of the map

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening, found in the review of P-443, 2026-12-23) |
| Depends on | P-443 |
| Route | major |
| Spec | docs/dialect.md ("Slices of those integers, maps of structs", P-429; "The elements of a Go slice field", P-443) |

## Goal
A write through a Go field or package variable of the type `map[K]Struct` reaches the Go map, or is reported.

## Scope
- in:
  - The field is bound as `var m: MutableMap<K, Struct>`, and each read of it is `rt.PtrValues(s.M)`: a new `map[K]*Struct`. Reading (`s.m["a"]`, `for`, `size`) and assigning the whole map (`s.m = all`, `rt.DerefValues(all)`) are right. Every change is lost without a warning. With `type Sub struct { M map[string]Opt }`, `M` filled by Go with `{"a": {Topic: "go"}}`:

    | Kotlin | Generated Go | Go sees afterwards |
    |---|---|---|
    | `s.m["a"] = v` | `rt.PtrValues(s.M)["a"] = v` | `a` unchanged (`"go"`) |
    | `s.m["b"] = v` | `rt.PtrValues(s.M)["b"] = v` | no key `b` |
    | `s.m["a"]?.qoS = 1` | `_t3 := rt.OrEmptyMap(rt.PtrValues(s.M))["a"]; if _t3 != nil { _t3.QoS = 1 }` | `QoS` unchanged (0) |
    | `s.m.remove("a")` | `delete(rt.OrEmptyMap(rt.PtrValues(s.M)), "a")` | `a` still there |
    | `s.m.clear()` | `clear(rt.PtrValues(s.M))` | unchanged |

  - Expected: `s.m[k] = v` is `s.M[k] = *v`, `remove` / `clear` / `size` / `containsKey` work on the Go map, `s.m[k]` copies one value instead of the whole map. A Go map value is not addressable: a member set on it (`s.m["a"]?.qoS = 1`) cannot be the element and gets the copy warning of P-443 (with the way to write it back, `s.m["a"] = x`).
  - Check the other map fields whose values Go holds in another form (`map[K][]byte`, `map[K]func(...)`, `map[K]uint32`, `map[K]error`) and package variables: right, or a diagnostic.
  - A use of the field as a shared `MutableMap` (a `var`, a parameter, a property) is reported, as for a slice.
- out: maps of pointers or of the same Go type on both sides (`map[string]*Opt`, `map[string]string`): the Go map itself already.

## Acceptance criteria
- [ ] Golden or e2e case with each row of the table: the write reaches Go or is warned about; Go's view is printed by a Go function.
- [ ] A golden case for the warning, with the shapes that put the copy back (no warning).
- [ ] dialect.md, ADR-0009 and the docs site name the behaviour; Definition of Done (CLAUDE.md) satisfied.

## Notes
- Token `mapvals` in `GoCalls` (read: `rt.PtrValues`, write: `rt.DerefValues`). `GoSliceFieldLowering` and the marker calls of `codegen/GoSlices.kt` are the pattern; its `CopyWrites` already tracks copies through safe calls, branches, lists and functions and only needs the map reads as another source.
- A write to a nil Go map panics in Go (`assignment to entry in nil map`); decide between the panic and `if s.M == nil { s.M = map[K]Struct{} }` (what `rt.OrEmptyMap` means for reads).

## Completion note (2026-12-23)

- **Fix.** The read of a Go field or package variable `map[K]Struct` is the Go map itself, no longer `rt.PtrValues(s.M)`. `GoSliceFieldLowering` (P-443) converts what each use moves: `s.M[k] = *v`, `rt.Lookup(s.M, k)` (a pointer to a copy, or nil), `rt.Ptr(rt.GetValue(s.M, k))`; `remove`, `clear`, `size`, `in`, `keys` work on the Go map, a `for` converts one value per turn, any other read-only use is `rt.PtrValues(s.M)`. The old value of `put` / `remove` is read with `rt.Lookup`. Also through a local `val`, safe calls, `with` / `apply`, nested structs, `t.m = s.m`; a Go function that takes the map gets Go's own.
- **Lost writes.** `CopyWrites` knows the map reads as another source of copies. They never become a place (`&m[k]` does not exist), so each write that is not put back is a warning, with a text of its own.
- **Nil map.** The existing rule for `map[K]V` with the same Go types is Go's panic (`GoError`, `assignment to entry in nil map`, dialect.md "Runtime errors"), so a `map[K]Struct` does the same; no map is made. One same-type case does not follow the rule, the value of `getOrPut`: P-453.
- **Diagnostics.** A use as `MutableMap` in a `var`, parameter, property, result, type argument, and `==`: these compiled before and worked on a copy.
- **Not there, a compile error for every map:** `putAll`, `+=`, `-=` on a `MutableMap` (the stdlib has no such function). Fields `map[K][]byte`, `map[K]uint32`, `map[K]error`, `map[K][]Struct`, functions with several results: the binder leaves them out of the stub.
- **Known limits.** The uncovered shapes of P-443 (a Go method that changes its receiver, a copy that is passed on) hold for a map value as well. `getOrDefault` copies the map for one read (`rt.GetOrDefault(rt.PtrValues(m), ...)`), so that the default stays the same object. A struct changed in the `Map` that a Go *function* returns is not warned about, as for slices.
- **Found in P-443.** `val x = xs.getOrNull(0)!!; x.topic = "b"` was not warned about (`!!` counted as storing the value): fixed here.
- **Test infrastructure.** No package of the Go standard library has such a field with a key that Kotlin supports, and a golden case cannot use a local Go module: `E2eRunner` compares the warnings of a build with `expected.warn` when a project has that file.
- **Docs.** dialect.md, ADR-0009 (amendment P-452), CHANGELOG. Docs site pages listed in the report.
- **Verification.** E2e `go_map_struct_fields` (new, with `expected.warn`; fails when a line is missing), `go_slice_func_fields`, `go_map_claims`, `go_result_conversions`, `go_binder_gaps`, `nats_client`, `go_value_structs`, `third_party` pass. Goldens: `go_map_struct_fields_unsupported` (new), the three of P-443 unchanged, 45 neighbours (maps, Go interop) pass. `launcher-sync.sh --check` up to date. The shape matrix of P-443 gives the same results. Full `goldenTest` and `check`: run by the sentinel.
