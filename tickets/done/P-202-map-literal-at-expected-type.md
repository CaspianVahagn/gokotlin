# P-202 · `mapOf("a" to 1.5)` declared as `Map<String, Double?>` is made at the declared type, not reported (found in P-196)

| Field | Value |
|---|---|
| Stage / WP | compiler (variance, P-122 follow-up), found in P-196 |
| Depends on | P-196 |
| Route | major |
| Spec | ADR-0019 (nullable boxes), ADR-0021 (variance), `IrToGo.exprAs` (`mapWidens`), `IrToGo.varargHole` |

## Goal
A map literal whose value type Kotlin infers narrower than the declared one compiles, as the literal of the declared map type.

## Scope
- in: `val m: Map<String, Double?> = mapOf("a" to 1.5)`: Kotlin infers `mapOf<String, Double>` (the lower bound of `V`), so the variable widens a `map[string]float64` to `map[string]*float64` and is the P-122 diagnostic (`a map of kotlin.collections.Map as kotlin.collections.Map (the Go map types differ; copy it with mapValues { })`). A literal with a `null` value, or `mapOf<String, Double?>(...)`, works (P-196). Like a tuple literal (P-192 `tupleLiteral`), a `mapOf(k to v, ...)` / `mutableMapOf` / `emptyMap()` given where a map of another Go type is expected could be made as the literal of the expected type, each value converted (`varargHole` already converts a value to the map's value type, P-196).
- check: the same for `listOf(1.5)` declared `List<Double?>` (probably `rt.PtrList` of the literal, a copy where the literal `[]*float64{rt.Ptr(1.5)}` would do; not verified) and `setOf`
- out: a map that is not a literal (stays the P-122 diagnostic)

## Deliverables
- `compiler/backend` (`exprAs`); golden case

## Acceptance criteria
- [ ] `val m: Map<String, Double?> = mapOf("a" to 1.5); println(m["a"]); println(m["z"])` prints `1.5` and `null`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found while writing the golden of P-196 (`map_nullable_value_from_tuple` uses a literal with a `null` value for this reason).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `IrToGo.exprAs` makes a collection literal whose Go type differs from the expected type in its element types as the literal of the expected type (`literalRetype`,
  `literalAs`): `listOf` / `emptyList` (as a `List` / `Collection`), `setOf` / `mutableSetOf` / `emptySet`, `mapOf` / `mutableMapOf` / `emptyMap` of `kotlin.collections`,
  no spread element. The call is generated once more as the same call (`IrCallImpl`, same symbol, arguments and offsets) with the expected type and its type arguments, so the
  intrinsic template (`$R{$0}`), `varargHole` (each map value converted to the map's value type since P-196; a list / set element now to the literal's type argument), data class
  keys (key structs) and hashed collections (`rt.HashMapOf` / `rt.HashSetOf`) work unchanged. `val m: Map<String, Double?> = mapOf("a" to 1.5)` is
  `map[string]*float64{"a": rt.Ptr(1.5)}` and prints `1.5` / `null`. A map that is not a literal stays the P-122 diagnostic. Checked as the ticket asks: `listOf(1.5)` declared
  `List<Double?>` was `rt.PtrList([]float64{1.5})` (a copy, correct), now `[]*float64{rt.Ptr(1.5)}`; `setOf(Sq(2))` as `Set<Shape>` was a vet error (P-201: diagnostic), now
  `rt.HashSetOf[Shape](NewSq(2))`; `listOf(n)` (`n: Int?`) as `List<Any?>` was the box diagnostic, now `[]any{rt.AnyOrNil(n)}`.
- Golden changes: new `collection_literal_at_expected_type` (the acceptance program, an argument, a result, a nullable expected type, `mutableMapOf` as `Map`, entries evaluated in
  order, values into `Any?` / `Any`, data class keys, hashed keys, lists of boxes / of an interface / of `Any?`, sets of an interface). Existing `.go` (output unchanged, literal
  instead of a copy): `generics_list_widening` (`rt.WidenList[any]([]int{1, 2, 3})` -> `[]any{1, 2, 3}`), `list_contains_all_equality` (`rt.WidenList[Message]([]*Log{L()})` ->
  `[]Message{L()}`), `widen_nullable_primitive_list` (`rt.PtrList([]int{1, 2, 3})` -> `[]*int{rt.Ptr(1), rt.Ptr(2), rt.Ptr(3)}`, the same for `[]string`).
- Deviations from ticket/spec (+ ADR link): none; lists and sets are retyped as well (the ticket's "check"). `mutableListOf` is not retyped (its `*[]T` is read as a slice and
  copied, correct); a list literal given as an `Iterable` keeps `rt.SliceIterable(rt.WidenList(...))` (`iterable_values`, performance only).
- Findings / open questions added to docs/open-questions.md: none.
- Verification (targeted only, owner rule; one run for P-201..P-204): `./gradlew goldenTest -Pcase=` each new case (`box_into_comparable_star`, `function_collection_adapters`, `collection_widen_unsupported`, `collection_literal_at_expected_type`, `nil_slice_copies`): PASS; existing neighbours one by one, all PASS (14 after `-PupdateGolden` of their `.go`, listed under P-202 / P-204): `array_api`, `array_api_2`, `chunked_lists`, `collection_fusion`, `collection_fusion_inline`, `collection_transforms`, `comparator_compare_by`, `enum_entry_bodies`, `enums`, `generics`, `generics_list_widening`, `generics_stdlib`, `go_bytes_bytearray`, `go_func_values`, `go_generics_slices`, `iterable_values`, `list_contains_all_equality`, `map_data_class_keys`, `map_iteration_api`, `numeric_members`, `operators`, `sort_descending`, `stdlib_collection_gaps`, `string_compare`, `vararg_spread_copy`, `widen_nullable_primitive_list`, `pair_collection_components`, `pair_equals_widened`, `pair_list_widen_unsupported`, `pair_map_widen_unsupported`, `pairs`, `pairs_variance`, `pair_transforms`, `pair_widen_nested_components`, `pair_widen_nullable_component`, `list_copy_slices_clone`, `list_function_widen_unsupported`, `list_function_box_widen_unsupported`, `function_list_widen`, `function_type_widening`, `widen_nullable_primitive_map`, `map_nullable_value_from_tuple`, `mixed_map_literal`, `collections_map_set`, `set_custom_equals`, `set_of_lists`, `set_operations`, `everyday_calls`, `nullable_collections`, `nullable_collections_more`, `star_projection`, `lambdas`, `lambdas_refs`, `go_func_field_reads`, `codegen_papercuts`, `go_iface_result`, `hashed_collections_usage`, `generic_set_element`, `data_class_collections`, `collections_unsupported`, `nullable_arrays`, `channel_variance_unsupported`, `go_tuples`, `go_result_tuple`, `map_custom_equals`, `equality`, `collections_iter`, `test_assertions`, `value_class`, `data_class`, `generic_map_lookup_elvis`, `list_plus_list`, `print_mutable_collections`, `sequences_basic`, `unsigned_basics`, `map_sorted_keys`, `collection_op_results`, `inline_member_generic_reified_safe_cast`, `numeric_edges`, `generic_class_key_comparable`, `hashed_generic_unsupported`, `generic_keyed_unsupported`, `go_error_identity`; `./gradlew :compiler:backend:test` PASS; `./gradlew :stdlib:checkStdlib` PASS. rt unchanged. Full gate, launcher and docs site not run / not edited (brief: the docs-site edits are in the report).
