# P-204 · Copies that are `slices.Clone` of a nil Go slice give `null`, not an empty list

| Field | Value |
|---|---|
| Stage / WP | correctness (found in P-197) |
| Depends on | P-197 |
| Route | major |
| Spec | ADR-0019 (every collection the program creates is non-nil; a nil Go slice under a non-null type is an empty list) |

## Goal
Every copy the stdlib makes of a list or array is non-nil, also when the receiver is a nil Go slice that a non-null `List` / `Array` stands for.

## Background
`slices.Clone(nil)` is `nil` (Go 1.22+ keeps nilness). The stdlib copies with `slices.Clone($0)` in `Array<T>.toList()` and the primitive `XArray.toList()`,
`List<T>.toTypedArray()`, `Array<T>.copyOf()` / `copyOfRange`, and `cloneForSort` (the copy that `sortedWith`, `sortedBy`, `sortedByDescending` sort). When the
receiver comes from Go as a nil slice (`filepath.Glob` finding nothing, an absent JSON field decoded into a non-null `List`), the result is nil: JSON `null`
instead of `[]`, `copy == null` true after the copy is assigned to a `List<T>?`, `rt.ToStringNull` prints `null`. Kotlin's copy of an empty list is an empty list.
P-197 made `toList()` / `toMutableList()` / `ArrayList(xs)` of a list `append([]T{}, xs...)` for this reason; these copies predate it.

## Scope
- in: the `slices.Clone($0)` templates above (`stdlib/src/kotlin/Array.kt`, `stdlib/src/kotlin/collections/Transforms.kt` `cloneForSort`); the same
  `append([]$T0{}, $0...)` form or an `rt` helper where `$T0` is not the element type (primitive arrays: `[]int{}` etc.).
- in: golden with a nil Go slice receiver for each (`glob(...)` as in `list_copy_slices_clone`), printing JSON and `== null` of the result.
- out: `chunked` / `windowed` (`copyRange` is only called on a non-empty range of a non-empty list), sequences.

## Acceptance criteria
- [ ] golden: each copy of a nil Go slice is `[]` in JSON and not `null`
- [ ] existing goldens only change in the copy form; no program output changes
- [ ] Definition of Done (CLAUDE.md)

## Completion note
- Date: 2026-12-11
- Summary: every `slices.Clone` copy template of the stdlib is `append($R{}, $0...)` (`copyOfRange`: `append($R{}, $0[$1:$2]...)`): `Array<T>.copyOf()` / `copyOfRange` /
  `toList()`, the same three of each primitive array, `List<T>.toTypedArray()`, `List<Byte>.toByteArray()` and the `toIntArray()` ... of the other primitive lists
  (`stdlib/src/kotlin/Array.kt`), and `cloneForSort` (the copy that `sortedWith` / `sortedBy` / `sortedByDescending` sort, `collections/Transforms.kt`). `$R` (the call's Go
  result type) is the element-typed slice for every one, primitive arrays included (`[]int{}`, `[]int8{}`, `[]rune{}`), so no `rt` helper is needed. The copy of a nil Go slice is
  empty and non-nil (ADR-0019), as `toList()` of a list since P-197. Out, as the ticket says: `copyRange` (`chunked` / `windowed`), the spread copy of a vararg (`f(*arr)`) and
  `values()` of an enum (a copy of a non-nil literal).
- Golden changes: new `nil_slice_copies` (receivers that are nil Go slices: an `Array<String>` and each primitive array field set by `json.Unmarshal` of `null`, `filepath.Glob`
  that finds nothing; each copy prints `false` and `[]`; non-empty copies own their backing array). Existing `.go` files changed only in the copy form
  (`slices.Clone(x)` -> `append([]T{}, x...)`, `slices.Clone(x[a:b:len(x)])` -> `append([]T{}, x[a:b]...)`), output unchanged: `array_api`, `array_api_2`, `collection_fusion`,
  `collection_transforms`, `comparator_compare_by`, `generics_stdlib`, `go_bytes_bytearray`, `go_func_values`, `map_data_class_keys`, `map_iteration_api`, `stdlib_collection_gaps`.
- Deviations from ticket/spec (+ ADR link): the golden builds nil arrays with `json.Unmarshal` of `null` (a Go function result `[]T` is a `List`, only `[]byte` is an array). Also
  changed: `List<Byte>.toByteArray()` and the other `List<X>.toXArray()` (same template, same hole).
- Findings / open questions added to docs/open-questions.md: Q550 resolved.
- Launcher: `launcher/` calls these copies (`Main.kt:33` `args.toList()`, `Tasks.kt:14` `sortedBy`, `Tasks.kt:22` `sortedWith`, `GradleTasks.kt:48` `sortedBy`,
  `tui/Fields.kt:102` `toTypedArray()`): `gokt/` (`Main.go:68`, `Tasks.go:72,142`, `GradleTasks.go:156`, `tui/Fields.go:198`) changes on the next `./gradlew launcherSync`, not run
  here (brief); `launcherCheck` needs it.
- Verification (targeted only, owner rule; one run for P-201..P-204): `./gradlew goldenTest -Pcase=` each new case (`box_into_comparable_star`, `function_collection_adapters`, `collection_widen_unsupported`, `collection_literal_at_expected_type`, `nil_slice_copies`): PASS; existing neighbours one by one, all PASS (14 after `-PupdateGolden` of their `.go`, listed under P-202 / P-204): `array_api`, `array_api_2`, `chunked_lists`, `collection_fusion`, `collection_fusion_inline`, `collection_transforms`, `comparator_compare_by`, `enum_entry_bodies`, `enums`, `generics`, `generics_list_widening`, `generics_stdlib`, `go_bytes_bytearray`, `go_func_values`, `go_generics_slices`, `iterable_values`, `list_contains_all_equality`, `map_data_class_keys`, `map_iteration_api`, `numeric_members`, `operators`, `sort_descending`, `stdlib_collection_gaps`, `string_compare`, `vararg_spread_copy`, `widen_nullable_primitive_list`, `pair_collection_components`, `pair_equals_widened`, `pair_list_widen_unsupported`, `pair_map_widen_unsupported`, `pairs`, `pairs_variance`, `pair_transforms`, `pair_widen_nested_components`, `pair_widen_nullable_component`, `list_copy_slices_clone`, `list_function_widen_unsupported`, `list_function_box_widen_unsupported`, `function_list_widen`, `function_type_widening`, `widen_nullable_primitive_map`, `map_nullable_value_from_tuple`, `mixed_map_literal`, `collections_map_set`, `set_custom_equals`, `set_of_lists`, `set_operations`, `everyday_calls`, `nullable_collections`, `nullable_collections_more`, `star_projection`, `lambdas`, `lambdas_refs`, `go_func_field_reads`, `codegen_papercuts`, `go_iface_result`, `hashed_collections_usage`, `generic_set_element`, `data_class_collections`, `collections_unsupported`, `nullable_arrays`, `channel_variance_unsupported`, `go_tuples`, `go_result_tuple`, `map_custom_equals`, `equality`, `collections_iter`, `test_assertions`, `value_class`, `data_class`, `generic_map_lookup_elvis`, `list_plus_list`, `print_mutable_collections`, `sequences_basic`, `unsigned_basics`, `map_sorted_keys`, `collection_op_results`, `inline_member_generic_reified_safe_cast`, `numeric_edges`, `generic_class_key_comparable`, `hashed_generic_unsupported`, `generic_keyed_unsupported`, `go_error_identity`; `./gradlew :compiler:backend:test` PASS; `./gradlew :stdlib:checkStdlib` PASS. rt unchanged. Full gate, launcher and docs site not run / not edited (brief: the docs-site edits are in the report).
