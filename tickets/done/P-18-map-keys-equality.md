# P-18 · Map/set keys by `equals`/`hashCode`, `rt`-free lookups (from P-10)

| Field | Value |
|---|---|
| Stage / WP | S2 (plan), post-POC; split from P-10 on 2026-12-02 |
| Depends on | R-01, P-10 |
| Route | research → scout |
| Spec | docs/open-questions.md Q11 Q67 Q73; docs/adr/0004 (collections) |

## Goal
`Map` / `Set` keyed by a data class or a class with `equals`/`hashCode` behaves as in Kotlin; common map lookups need no `rt`.

## Scope
- in: Q11 class-typed keys (a representation decided in an ADR: comparable value keys for data classes of comparable fields, a hash-bucket map otherwise); Q67 statement-level `_, ok := m[k]`; Q73 `make`-based preallocation
- out: everything else of P-10

## Owner decisions (2026-12-03)
- Q11: **option (a) only.** A data class whose fields are all comparable (recursively: nested data classes through generated key structs) is a Go value key (`map[PointKey]V`); every other class-typed key (custom `equals`, non-comparable fields such as a `List`, lists as keys) keeps a clear diagnostic that names the alternatives (an `Int`/`String`/data-class key).
- The hash-bucket map (`rt.HashMap`, keys by `hashCode`/`equals`) is **not** part of P-18; it is ticket P-25, for concrete code only, if a program needs `Set<List<Int>>` or custom-equals keys.
- Q67 (`v, ok := m[k]` without `rt`) and Q73 (`make` preallocation) as in the scope.

## Acceptance criteria
- [x] ADR; golden cases `map_data_class_keys`, `set_custom_equals`, `map_lookup_no_rt`
- [x] Q11 Q67 Q73 dispositioned; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-03
- Summary: option (a) of the owner decision. **Q11:** a data class of comparable constructor properties (numbers, `String`, `Boolean`, `Char`, enums, value classes, nested such data classes) is stored as a generated key struct (`PointKey`, `AsKey()` / `AsValue()` / `String()` / `HashCode()` next to the class), so `Map<Point, V>` is `map[PointKey]V`; the key is converted at `m[k]`, `m[k] = v`, `put`, `remove`, `containsKey`, `getOrDefault`, `getValue`, `in`, `add`, in `setOf` / `mapOf` literals, and back to an instance as the first statement of every loop over a set / map (so all inline stdlib loops work: `toSet`, `distinct`, `groupBy`, `associateBy`, `filter`, `toList` ...); `entries` is `rt.EntriesBy`. A plain class is a key by identity (Go pointer). Everything else is reported with the reason and the alternatives (`TypeMapper.keyProblem`); an intrinsic that does not know key structs on such a collection is reported. New: `codegen/MapKeys.kt` (analysis + scan), `ClassCodegen.keyStruct`, `GoNaming.keyType`, `rt.EntriesBy`. **Q67:** `if` conditions that are exactly a presence test, `val has = m.containsKey(k)`, and `val v = m.getOrDefault(k, d)` (constant / local `d`) are `_, ok := m[k]` forms, no `rt` (`IrToGo.presenceCall`, `lookupVariable`, flag name `ok` / `ok_1` by `freeName`). **Q73:** `result := []T{}` + `slices.Grow` is `make([]T, 0, n)` for a private list (`IrToGo.presized`); the fresh `&[]T{}` form is unchanged. Goldens `map_data_class_keys`, `set_custom_equals` (diagnostics), `map_lookup_no_rt`; docs: ADR-0024, dialect.md (Collections).
- Deviations from ticket/spec (+ ADR link): `Float` / `Double` fields and nullable fields are reported, not handled (ADR-0024, Q218). Q67 covers the statement forms only (expression-position tests and `m[k] ?: d` keep `rt`). [ADR-0024](../../docs/adr/0024-map-keys-data-classes.md).
- Findings / open questions added to docs/open-questions.md: Q218 (floats, instance identity of read-back keys, generic declarations over `Set<T>` (already reported: a type parameter is no key; golden `generic_keyed_unsupported`), remaining `rt.Lookup` / `rt.HasKey` forms, `sorted()` of a keyed set); Q11, Q67, Q73 resolved.
- Verification: `./gradlew check :cli:test e2eTest` green (222 golden cases + 5 e2e apps); `(cd rt && gofmt -l . && go vet ./... && go test ./...)` clean; `bind/` untouched. Existing goldens changed (generated `.go` only, by the Q67 / Q73 forms): collection_chain, collection_op_results, collection_transforms, collections_core, collections_map_set, destructuring, enum_entry_bodies, enums, everyday_calls, generics_stdlib, map_iteration_api, nullable_collections_more, pair_transforms, sequences_basic, set_operations; `.err` text (new key message): collections_unsupported, generics_unsupported (type-parameter key text); new cases also `generic_keyed_unsupported`.
