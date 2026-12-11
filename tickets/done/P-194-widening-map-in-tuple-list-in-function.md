# P-194 · Widening holes next to tuples: a `Map` component of a tuple, a list of boxes / tuples / functions inside a function type (found in P-192)

| Field | Value |
|---|---|
| Stage / WP | compiler (variance, S3-27 / ADR-0021 follow-up), found in P-192 |
| Depends on | P-192 |
| Route | major |
| Spec | ADR-0021 (variance), `IrToGo.tupleConv` / `widenPart`, `IrToGo.convertGo`, `IrToGo.listWiden`, `rt.Widen`, `rt.WidenList` |

## Goal
No covariant use of a `Map` or a `List` panics or keeps a box at run time: each is converted, or a diagnostic with `.kt:line:col`.

## Scope
- in: a `Map` component of a tuple widened to another Go map type (`Pair<Map<String, Double>, Int>` as `Pair<Map<String, Double?>, Int>`): today `ClassCastException: interface conversion: interface {} is map[string]float64, not map[string]*float64` (`rt.Widen` in `rt.WidenPair`). A single map value is the diagnostic of `mapWidens` (P-122); the tuple should say the same (as Q471 does for a list inside a tuple)
- in: a list inside a function type, `() -> List<Int?>` as `() -> List<Any?>` (result) or a parameter of such a list: `convertGo` emits `rt.WidenList[any](f())`, which keeps the `*int` boxes in the `any` elements (`f()[0] is Int` is `false`, silently wrong); `listWiden` rejects a list of boxes, tuples and functions of another Go type for a single list value, `convertGo` skips that check
- out: lists inside a tuple (Q471, a diagnostic); `==` of tuples of other type arguments (P-195)

## Deliverables
- the checks (or conversions) in `compiler/backend`; golden diagnostic cases

## Acceptance criteria
- [x] both programs are a diagnostic (or print the Kotlin result: `1`, then `true`), never a panic or `false`:
  ```kotlin
  fun maps(p: Pair<Map<String, Double>, Int>): Pair<Map<String, Double?>, Int> = p
  fun main() { println(maps(Pair(mapOf("a" to 1.0), 1)).first.size) }
  ```
  ```kotlin
  fun lists(f: () -> List<Int?>): () -> List<Any?> = f
  fun main() { println(lists { listOf(1, null) }()[0] is Int) }
  ```
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Both verified in P-192 (Q542, Q543). The tuple widening of P-192 builds a tuple component by component where `rt.Widen` is not enough (`ownConversion`): a map component could join it with the diagnostic of `mapWidens`; `convertGo` could share `listWiden`'s element check (it has the `IrElement` for the position).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: both acceptance programs are diagnostics (`compiler/backend/.../IrToGo.kt`). Tuples: the Q471 check (`tupleListProblem`, now `tupleCollectionProblem`) also reports a map component of another Go map type (`mapWidens`, the P-122 check of a single map; also inside a nested tuple, a `Triple`, and a function component returning such a map through the adapter), and any other collection component whose Go type differs and that `rt.Widen` would only panic on: a `Set` of other elements, a `MutableList` as a `List`, a `List` as an `Iterable` (only `Any` takes every collection as it is). Function types: `listWiden`'s element check is a shared `listElementProblem`, used by `listWiden` and by `convertGo` (the adapter of a function type, a result or a parameter), so `() -> List<Int?>` as `() -> List<Any?>` is reported instead of keeping the boxes; the check also rejects a list of lists or maps of another Go type (`List<List<Sq>>` as `List<List<Shape>>` panicked in `rt.WidenList`, single values too). `convertGo` reports a map of another Go map type (`() -> Map<String, Double>` as `() -> Map<String, Double?>`, before: Go that does not compile) with the message of `mapWidens` (`mapWidenProblem`, shared with `exprAs`). The valid list conversions in an adapter are unchanged (`rt.WidenList`, `rt.PtrList`; new positive golden).
- Golden changes: new diagnostic cases `pair_map_widen_unsupported` (7 diagnostics: the acceptance program, nested tuple, Triple, function component, Set, MutableList, Iterable) and `list_function_box_widen_unsupported` (7: the acceptance program, a parameter, lists of tuples / functions inside a function type, a map result, single lists of lists / maps), both `.err` written by hand; new output case `function_list_widen` (a list result widened to an interface / to boxes / to `Any`, a list parameter: `rt.WidenList` / `rt.PtrList` in the adapter, prints `13`, `1.5 1`, `true`, `1`) and `pair_collection_components` (collection components that keep their Go type or go into `Any`, and a user class implementing `Iterable` as an `Iterable` component, stay `rt.WidenPair` / the same tuple: the check does not over-report). Existing goldens unchanged.
- Deviations from ticket/spec (+ ADR link): diagnostics, not conversions (the ticket allows both; consistent with single lists and maps). Beyond the two named cases, the same hole for a `Set` / `MutableList` / `Iterable` inside a tuple and for nested lists / maps in a list is closed with the same diagnostics (all panicked at run time).
- Findings / open questions added to docs/open-questions.md: Q542 and Q543 resolved; new ticket P-201 (an adapter of a `MutableList` / `Iterable` / `Set` result and a single `Set<Sq>` as `Set<Shape>` emit Go that does not compile; verified, not fixed here).
- Verification (one run for P-194, P-195, P-196): `./gradlew goldenTest -Pcase=` each new case (`map_nullable_value_from_tuple`, `pair_equals_widened`, `pair_map_widen_unsupported`, `list_function_box_widen_unsupported`, `function_list_widen`, `pair_collection_components`): PASS; the 71 existing cases that use map literals, `rt.Equals` / hashed collections, tuples or list / function widening (`array_api`, `codegen_papercuts`, `collection_op_results`, `collections_hidden_helper`, `collections_iter`, `collections_map_set`, `collections_unsupported`, `collection_transforms`, `concurrent_sync`, `data_class`, `data_class_collections`, `data_object_sealed`, `destructuring`, `enums`, `equality`, `everyday_calls`, `expression_body_unit_inline`, `function_type_widening`, `generic_class_key_comparable`, `generic_keyed_unsupported`, `generic_map_lookup_elvis`, `generic_nullable_t`, `generics`, `generic_set_element`, `generics_list_widening`, `generics_stdlib`, `go_error_identity`, `go_func_field_reads`, `go_iface_result`, `go_result_tuple`, `go_struct_embedding`, `go_tuples`, `hashed_collections_usage`, `hashed_generic_unsupported`, `http_dsl_server`, `iterable_values`, `lambdas_refs`, `list_contains_all_equality`, `list_contains_equality`, `list_function_widen_unsupported`, `list_index_of_equality`, `list_last_index_of_equality`, `list_plus_list`, `list_remove_equality`, `map_custom_equals`, `map_data_class_keys`, `map_iteration_api`, `map_lookup_no_rt`, `map_sorted_keys`, `mixed_map_literal`, `nullability`, `nullable_collections`, `nullable_collections_more`, `pair_list_widen_unsupported`, `pairs`, `pairs_variance`, `pair_transforms`, `pair_widen_nested_components`, `pair_widen_nullable_component`, `print_mutable_collections`, `sequences_basic`, `set_custom_equals`, `set_of_lists`, `star_projection`, `stdlib_gaps_genki2`, `test_assertions`, `unsigned_basics`, `unsigned_more`, `value_class`, `widen_nullable_primitive_list`, `widen_nullable_primitive_map`): all PASS, unchanged; `./gradlew :compiler:backend:test` green; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` clean / ok. Full gate not run (owner rule: targeted verification only). Docs site not edited here (shared with parallel agents): the edits to apply are in the report.
