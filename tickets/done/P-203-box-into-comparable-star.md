# P-203 · A box given as `Comparable<*>?` (the inferred type of a mixed literal) keeps the box: `is Double` is `false` (found in P-196)

| Field | Value |
|---|---|
| Stage / WP | compiler (nullable values, ADR-0019 / Q103 follow-up), found in P-196 |
| Depends on | — |
| Route | major |
| Spec | ADR-0019 (nullable boxes), `IrToGo.exprAs` (the `rt.AnyOrNil` case), `TypeMapper` (`Comparable<*>` is `any`) |

## Goal
A nullable value type (`Double?`, a `*float64`) that goes where Go has `any` holds the value or nil, whatever Kotlin type that `any` stands for.

## Scope
- in: `mapOf("n" to d, "s" to "x")` with `d: Double?`: Kotlin infers `Map<String, Comparable<*>?>` (the common supertype), Go's value type is `any`, and the entry is the box `*float64` (`exprAs` unboxes with `rt.AnyOrNil` only where the expected type is `Any`). Reading it back as `Any?` gives `v is Double` `false` where Kotlin says `true` (silently wrong, verified 2026-12-11). The same probably for `listOf(1, "a", d)` and any other place a box meets `Comparable<*>` (or another Kotlin type that maps to `any`).
- out: a box into `Any` (works, Q103)

## Deliverables
- `compiler/backend` (`exprAs`, `convertGo`, `widenPart`: the same rule wherever a box goes into `any`); golden case

## Acceptance criteria
- [ ] prints `true` (Kotlin's result):
  ```kotlin
  fun main() {
      val d: Double? = 1.5
      val mixed = mapOf("n" to d, "s" to "x")
      val v: Any? = mixed["n"]
      println(v is Double)
  }
  ```
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
`rt.Equals`, `rt.HashCode` and `rt.ToString` read a box as its value (P-195), so only type tests and casts see the box.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `TypeMapper.isGoAny(t)` is true when Go's type of `t` is `any`, whatever Kotlin type it stands for (`Any`, a named empty interface of a stub, `Comparable<*>`, an erased
  generic class). `IrToGo` uses it wherever a box goes into an `any` (`rt.AnyOrNil`): `exprAs`, `convertGo` (function results / parameters) and `widenPart` (tuple components,
  no more `rt.Widen[any](rt.AnyOrNil(x))`), and in `intrinsicArg` for a box stored through a type parameter whose Go type is `any` (`mm["m"] = d` of a `MutableMap<String,
  Comparable<*>?>`, `MutableList<Any?>.add(n)`, `anyMap.put(k, d)`: these kept the box even for `Any?`, `expr(a)`). The same predicate is used for the nil interface of a
  nullable class reference (`rt.IfaceOrNil`), which had the same hole (`mapOf("v" to nullVersion, "s" to "x")["v"] == null` was `false`). The acceptance program prints `true`.
- Golden changes: new `box_into_comparable_star` (the acceptance program, a null box, `listOf(1, "a", d, n, none)`, `mutableMapOf` with `set`, a `Comparable<*>?` variable, a
  result, a function result, a tuple component, a nil class reference in the same map, `MutableList<Any?>.add`, `MutableMap<String, Any?>` set / put, `MutableList<Comparable<*>?>`,
  casts back through `Any?`; output checked against Kotlin's semantics by hand). Existing goldens unchanged by P-203.
- Deviations from ticket/spec (+ ADR link): the nil-interface case of a nullable class reference into `Comparable<*>?` and the box stored through a type parameter (also for
  `Any?`) are fixed with the same rule; both were silently wrong.
- Findings / open questions added to docs/open-questions.md: Q548 resolved; Q554 (`is` / `as` on a `Comparable<*>` operand is reported though Go's type is `any`; new ticket
  P-207).
- Verification (targeted only, owner rule; one run for P-201..P-204): `./gradlew goldenTest -Pcase=` each new case (`box_into_comparable_star`, `function_collection_adapters`, `collection_widen_unsupported`, `collection_literal_at_expected_type`, `nil_slice_copies`): PASS; existing neighbours one by one, all PASS (14 after `-PupdateGolden` of their `.go`, listed under P-202 / P-204): `array_api`, `array_api_2`, `chunked_lists`, `collection_fusion`, `collection_fusion_inline`, `collection_transforms`, `comparator_compare_by`, `enum_entry_bodies`, `enums`, `generics`, `generics_list_widening`, `generics_stdlib`, `go_bytes_bytearray`, `go_func_values`, `go_generics_slices`, `iterable_values`, `list_contains_all_equality`, `map_data_class_keys`, `map_iteration_api`, `numeric_members`, `operators`, `sort_descending`, `stdlib_collection_gaps`, `string_compare`, `vararg_spread_copy`, `widen_nullable_primitive_list`, `pair_collection_components`, `pair_equals_widened`, `pair_list_widen_unsupported`, `pair_map_widen_unsupported`, `pairs`, `pairs_variance`, `pair_transforms`, `pair_widen_nested_components`, `pair_widen_nullable_component`, `list_copy_slices_clone`, `list_function_widen_unsupported`, `list_function_box_widen_unsupported`, `function_list_widen`, `function_type_widening`, `widen_nullable_primitive_map`, `map_nullable_value_from_tuple`, `mixed_map_literal`, `collections_map_set`, `set_custom_equals`, `set_of_lists`, `set_operations`, `everyday_calls`, `nullable_collections`, `nullable_collections_more`, `star_projection`, `lambdas`, `lambdas_refs`, `go_func_field_reads`, `codegen_papercuts`, `go_iface_result`, `hashed_collections_usage`, `generic_set_element`, `data_class_collections`, `collections_unsupported`, `nullable_arrays`, `channel_variance_unsupported`, `go_tuples`, `go_result_tuple`, `map_custom_equals`, `equality`, `collections_iter`, `test_assertions`, `value_class`, `data_class`, `generic_map_lookup_elvis`, `list_plus_list`, `print_mutable_collections`, `sequences_basic`, `unsigned_basics`, `map_sorted_keys`, `collection_op_results`, `inline_member_generic_reified_safe_cast`, `numeric_edges`, `generic_class_key_comparable`, `hashed_generic_unsupported`, `generic_keyed_unsupported`, `go_error_identity`; `./gradlew :compiler:backend:test` PASS; `./gradlew :stdlib:checkStdlib` PASS. rt unchanged. Full gate, launcher and docs site not run / not edited (brief: the docs-site edits are in the report).
