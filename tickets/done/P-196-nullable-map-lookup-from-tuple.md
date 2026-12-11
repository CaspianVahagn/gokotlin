# P-196 · `Map<K, V?>[key]` on a map read from a tuple emits `**V` (vet error)

| Field | Value |
|---|---|
| Stage / WP | found in P-192 (2026-12-11), not investigated |
| Depends on | — |
| Route | major |
| Spec | ADR-0019 (nullable boxes), dialect "Maps" |

## Goal
A lookup `m[key]` on a `Map<String, Double?>` that was read from a `Pair` / `Triple` component compiles to Go that `go vet` accepts and returns the Kotlin value.

## Background
The P-192 agent saw, while probing, that `Map<String, Double?>[key]` on a map read from a tuple emits `rt.Lookup(...)` of type `**float64`, which is a vet error. Not reproduced in a golden yet.

## Acceptance criteria
- [x] reproduce in a golden (`map_nullable_value_from_tuple`); the program prints the looked-up value and `null` for a missing key
- [x] check the same lookup on a map from a plain variable, a property and a function result, so the fix is not tuple-specific by accident
- [x] Definition of Done (CLAUDE.md)

## Completion note
- Date: 2026-12-11
- Summary: reproduced: not tuple-specific. Every `m[k]` of a map whose value type is a nullable value type (`Map<String, Double?>`, a `map[string]*float64`) was `rt.Lookup(m, k)`, a `**float64` (vet error), on a tuple component, a destructured tuple, a variable, a property and a call alike; `mapOf("a" to 1.5, "b" to null)` of such a map was not compilable either (`map[string]*float64{"a": 1.5}`). Fixes in `IrToGo.kt`: the intrinsic's template for a reference (`refTarget`, `m[k]`) is taken when the result's box is the map's own value type (`ownBox`: the declared result is `V?` of the receiver's type parameter `V`, and `V` is that nullable type), so `m[k]` is the stored box, nil for a missing key; the same for an `rt.HashMap` (`GetRef`) and a map of data class keys. The value of a `k to v` entry of a map literal is converted to the map's value type as any argument is when the Go types differ (`varargHole`: `rt.Ptr(1.5)`, an `Int?` into a `Map<String, Any?>` is its value); an entry whose Go type is the map's keeps the old path.
- Golden changes: new `map_nullable_value_from_tuple` (lookups on a Pair / Triple component, a call returning a tuple, a destructured tuple, a variable, a property and a call; `?:`, `?.`, `containsKey` of a null value, a `MutableMap<String, Int?>` with a stored null, a data class key, an `rt.HashMap` key, a nullable value into `Map<String, Any?>`). Existing goldens unchanged.
- Deviations from ticket/spec (+ ADR link): the map literal conversion is outside the ticket's lookup but needed to build the map the golden reads.
- Findings / open questions added to docs/open-questions.md: Q548 (a box given as `Comparable<*>?`, the type Kotlin infers for a mixed literal, stays a box in the `any`: `is Double` is `false`; pre-existing, ticket P-203); new ticket P-202 (`val m: Map<String, Double?> = mapOf("a" to 1.5)` is the P-122 diagnostic, Kotlin infers `Map<String, Double>`).
- Verification (P-194, P-195, P-196): `./gradlew goldenTest -Pcase=` each new case (`map_nullable_value_from_tuple`, `pair_equals_widened`, `pair_map_widen_unsupported`, `list_function_box_widen_unsupported`, `function_list_widen`, `pair_collection_components`): PASS; the 71 existing cases that use map literals, `rt.Equals` / hashed collections, tuples or list / function widening (`array_api`, `codegen_papercuts`, `collection_op_results`, `collections_hidden_helper`, `collections_iter`, `collections_map_set`, `collections_unsupported`, `collection_transforms`, `concurrent_sync`, `data_class`, `data_class_collections`, `data_object_sealed`, `destructuring`, `enums`, `equality`, `everyday_calls`, `expression_body_unit_inline`, `function_type_widening`, `generic_class_key_comparable`, `generic_keyed_unsupported`, `generic_map_lookup_elvis`, `generic_nullable_t`, `generics`, `generic_set_element`, `generics_list_widening`, `generics_stdlib`, `go_error_identity`, `go_func_field_reads`, `go_iface_result`, `go_result_tuple`, `go_struct_embedding`, `go_tuples`, `hashed_collections_usage`, `hashed_generic_unsupported`, `http_dsl_server`, `iterable_values`, `lambdas_refs`, `list_contains_all_equality`, `list_contains_equality`, `list_function_widen_unsupported`, `list_index_of_equality`, `list_last_index_of_equality`, `list_plus_list`, `list_remove_equality`, `map_custom_equals`, `map_data_class_keys`, `map_iteration_api`, `map_lookup_no_rt`, `map_sorted_keys`, `mixed_map_literal`, `nullability`, `nullable_collections`, `nullable_collections_more`, `pair_list_widen_unsupported`, `pairs`, `pairs_variance`, `pair_transforms`, `pair_widen_nested_components`, `pair_widen_nullable_component`, `print_mutable_collections`, `sequences_basic`, `set_custom_equals`, `set_of_lists`, `star_projection`, `stdlib_gaps_genki2`, `test_assertions`, `unsigned_basics`, `unsigned_more`, `value_class`, `widen_nullable_primitive_list`, `widen_nullable_primitive_map`): all PASS, unchanged; `./gradlew :compiler:backend:test` green; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` clean / ok. Full gate not run (owner rule: targeted verification only). Docs site not edited here (shared with parallel agents): the edits to apply are in the report.
