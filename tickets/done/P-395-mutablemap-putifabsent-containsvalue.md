# P-395 · stdlib: `MutableMap.putIfAbsent`, `Map.containsValue`, `MutableSet` `+=`

| Field | Value |
|---|---|
| Stage / WP | S9 hardening |
| Depends on | — |
| Route | drone |
| Spec | docs/spec/ (stdlib), stdlib/src |

## Goal
Add the missing stdlib members found while writing the P-393 golden.

## Scope
- in: `MutableMap.putIfAbsent(k, v): V?`, `Map.containsValue(v): Boolean` (Kotlin semantics, `==` equality), check whether `MutableSet` / `MutableCollection` `plusAssign` (`s += x` on a `val`) resolves and add it if missing.
- out: `Set<Any>` / `Map<Any, V>` keys (refused by the P-18 key rule).

## Deliverables
- `stdlib/src/...` (inline Kotlin first, per CLAUDE.md conventions)
- `tests/golden/map_put_if_absent_contains_value/` (new)

## Acceptance criteria
- [ ] golden covers `putIfAbsent` (absent, present, present with null value for `V?`), `containsValue` (present, absent, a data class value), `s += x` on a `val` `MutableSet<String>`
- [ ] Definition of Done (CLAUDE.md) satisfied, docs site stdlib/collections page if it lists map members

## Completion note

- Date: 2026-12-19
- Summary: `MutableMap.putIfAbsent(key, value): V?` (MutableCollections.kt, after `getOrPut`): reads `this[key]`, puts when the current value is null, returns the current value (Kotlin/JVM: a present null is replaced and the result is null). `Map.containsValue(value)` (MapTransforms.kt, after `contains`): an inline loop over `for ((_, v) in this)` with `==`, no copy of the values. `MutableSet` `plusAssign(element)`, `plusAssign(elements: Collection<E>)` and `minusAssign(element)` (MutableCollections.kt, after the `MutableList` forms): `s += x` on a `val` set was an error before (Kotlin resolved `s = s + x` and reported the `val` reassignment).
- Deviations: none. The ticket's `MutableSet` `+=` had to be added (it did not resolve). Docs: `../gokotlinDocs/src/content/docs/guide/collections.mdx` edited (Maps bullet and the `val` `+=` bullet); not published. `docs/dialect.md` got one table row (member mapping).
- Findings added: none.
- Golden: `tests/golden/map_put_if_absent_contains_value/` (`.kt`, `.go` generated, `.out` written by hand from Kotlin semantics and matched by the run). The `.kt` prints `m.size` and `m["c"]` instead of the whole map because a Go map prints in unspecified order.
- Verification: `./gradlew goldenTest -Pcase=map_put_if_absent_contains_value` -> PASS. Targeted regression goldens (`collections_map_set`, `collections_core`, `mutable_list_plus_assign`, `set_operations`, `any_element_constant_type`, `hashed_collections_usage`, `list_read_eval_order`, `nullable_ref_into_iface_collection`, `readable_getorput_statement`, `value_class_multi_field_uses`, `collection_literal_at_expected_type`, `collection_op_results`, `collection_fusion`, `collections_iter`, `everyday_calls`, `function_collection_adapters`, `map_data_class_keys`, `set_of_lists`, `map_iteration_api`, `go_defined_map_type`, `generic_map_lookup_elvis`) -> all PASS.
