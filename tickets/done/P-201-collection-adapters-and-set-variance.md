# P-201 · Function-type adapters of a `MutableList` / `Iterable` / `Set` result, and `Set` covariance: Go that does not compile (found in P-194)

| Field | Value |
|---|---|
| Stage / WP | compiler (variance, ADR-0021 follow-up), found in P-194 |
| Depends on | P-194 |
| Route | major |
| Spec | ADR-0021 (variance), ADR-0004 (lists), `IrToGo.convertGo`, `IrToGo.exprAs` (`iterableOf`, `listValue`) |

## Goal
A covariant use of a collection inside a function type, and of a `Set`, is converted or a gokotlin diagnostic with `.kt:line:col`, never Go that `go vet` rejects.

## Scope
- in: `convertGo` (the adapter closure of a function type) has no case for a collection whose Go type differs other than a `List` of another element type and a map (P-194): `() -> MutableList<Int>` as `() -> List<Int>` emits `return f()` of a `*[]int` where `[]int` is needed, `() -> List<Sq>` as `() -> Iterable<Shape>` returns a `[]*Sq` as an `rt.Iterable[Shape]`, `() -> Set<Sq>` as `() -> Set<Shape>` a set of another Go type (all vet errors, verified 2026-12-11). A single value has the conversions (`listValue` / `rt.ListOrNil`, `iterableOf` / `rt.SliceIterable`): the adapter could share them over a Go value.
- in: a single `Set<Sq>` given as `Set<Shape>`: `cannot use s (variable of type map[*Sq]struct{}) as *rt.HashSet[Shape]` (vet error; a set of an interface is an `rt.HashSet`). Probably a diagnostic like `mapWidens` (or a copy).
- out: the same inside a tuple (P-194 reports them)

## Deliverables
- the conversions or checks in `compiler/backend`; golden cases (output or diagnostics)

## Acceptance criteria
- [ ] each of these is a diagnostic or prints the Kotlin result, never a vet error:
  ```kotlin
  interface Shape { fun area(): Int }
  class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
  fun ml(f: () -> MutableList<Int>): () -> List<Int> = f
  fun its(f: () -> List<Sq>): () -> Iterable<Shape> = f
  fun sets(f: () -> Set<Sq>): () -> Set<Shape> = f
  fun set(s: Set<Sq>): Set<Shape> = s
  ```
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found while fixing P-194. `convertGo`'s final `else -> g` passes every other Go type through unchanged; a safety net there (a collection of another Go type that no case converts) would turn the remaining holes into diagnostics, but watch named Go map types (`gin.H` is assignable to `map[string]any`).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `compiler/backend/.../IrToGo.kt`. `convertGo` (the adapters of function types, result and parameters) converts a list whose Go type differs through the new `listConv`, the
  conversions of a single value over a Go value: a `MutableList` is the slice it points to (`*f()`, `rt.ListOrNil` for a nullable one), elements of another Go type are
  `rt.PtrList` / `rt.WidenList` (the `listElementProblem` check stays), and an `Iterable` target is `rt.SliceIterable[T](...)` (`rt.IterableOrNil` for a nullable list). The
  case sits before the nil-interface case (`rt.IfaceOrNil`), which no longer takes a collection into a non-`any` interface (a `MutableList<Int>?` as `Iterable<Int>?` was
  `rt.IfaceOrNil[rt.Iterable[int]](p)`, a run-time panic; also fixed for a single value in `exprAs`, which now goes to `iterableOf`). A function result that is itself a
  function of another Go func type gets its own adapter (`funcAdapter`, was `return f()` of the wrong type). Sets: `setWidens` / `setWidenProblem` report a `Set<Sq>` used as
  `Set<Shape>` (single value in `exprAs`, nullable too, and in an adapter): `a Set<Sq> as Set<Shape> (the Go set types differ; copy it with map<Sq, Shape> { it }.toSet())`
  (the suggested copy is in golden `function_collection_adapters`). Safety net (the ticket's note): `collectionHole` reports any other collection of the stdlib whose Go type
  differs and that no case converts (a `Set` as an `Iterable`, an `Iterable<Sq>` as `Iterable<Shape>`), in an adapter and for a single `Iterable` value; it compares
  `TypeMapper.map` results (a named Go map alias such as `gin.H` is the same `map[string]any` there) and leaves `any` targets and type parameters alone. `listElementProblem` uses
  it too, so a list of sets / of `MutableList`s widened to a list of other collections is reported instead of panicking in `rt.WidenList`. Diagnostics name types with their
  arguments (`typeText`).
- Golden changes: new `function_collection_adapters` (the ticket's `ml` and `its`, a list as `Iterable` of the same element type, a `MutableList` as `Iterable` / as a wider `List` /
  as boxes, nullable results nil and non-nil, parameters, a nested function result, the adapter called twice, a nullable `MutableList` as a nullable `Iterable` single value, the set
  copy the diagnostic suggests; output checked by hand); new diagnostic `collection_widen_unsupported` (the ticket's `sets` and `set`, nullable and mutable sets, a set parameter, a set
  as an `Iterable`, `Iterable` as `Iterable`, lists of sets / `MutableList`s, a single `Iterable`, a nullable set as an `Iterable`, a local; `.err` from the compiler output, reviewed).
  Existing goldens unchanged by P-201.
- Deviations from ticket/spec (+ ADR link): none. Sets are diagnostics (the ticket allows it), conversions where one is clear. Beyond the named cases: the nil-interface hole of a
  nullable `MutableList` as `Iterable`, the nested function adapter and lists of collections (same family, each was a vet error or a panic).
- Findings / open questions added to docs/open-questions.md: Q555 (a user class implementing `Iterable<Sq>` as `Iterable<Shape>` is still a vet error, verified; new ticket P-208).
- Verification (targeted only, owner rule; one run for P-201..P-204): `./gradlew goldenTest -Pcase=` each new case (`box_into_comparable_star`, `function_collection_adapters`, `collection_widen_unsupported`, `collection_literal_at_expected_type`, `nil_slice_copies`): PASS; existing neighbours one by one, all PASS (14 after `-PupdateGolden` of their `.go`, listed under P-202 / P-204): `array_api`, `array_api_2`, `chunked_lists`, `collection_fusion`, `collection_fusion_inline`, `collection_transforms`, `comparator_compare_by`, `enum_entry_bodies`, `enums`, `generics`, `generics_list_widening`, `generics_stdlib`, `go_bytes_bytearray`, `go_func_values`, `go_generics_slices`, `iterable_values`, `list_contains_all_equality`, `map_data_class_keys`, `map_iteration_api`, `numeric_members`, `operators`, `sort_descending`, `stdlib_collection_gaps`, `string_compare`, `vararg_spread_copy`, `widen_nullable_primitive_list`, `pair_collection_components`, `pair_equals_widened`, `pair_list_widen_unsupported`, `pair_map_widen_unsupported`, `pairs`, `pairs_variance`, `pair_transforms`, `pair_widen_nested_components`, `pair_widen_nullable_component`, `list_copy_slices_clone`, `list_function_widen_unsupported`, `list_function_box_widen_unsupported`, `function_list_widen`, `function_type_widening`, `widen_nullable_primitive_map`, `map_nullable_value_from_tuple`, `mixed_map_literal`, `collections_map_set`, `set_custom_equals`, `set_of_lists`, `set_operations`, `everyday_calls`, `nullable_collections`, `nullable_collections_more`, `star_projection`, `lambdas`, `lambdas_refs`, `go_func_field_reads`, `codegen_papercuts`, `go_iface_result`, `hashed_collections_usage`, `generic_set_element`, `data_class_collections`, `collections_unsupported`, `nullable_arrays`, `channel_variance_unsupported`, `go_tuples`, `go_result_tuple`, `map_custom_equals`, `equality`, `collections_iter`, `test_assertions`, `value_class`, `data_class`, `generic_map_lookup_elvis`, `list_plus_list`, `print_mutable_collections`, `sequences_basic`, `unsigned_basics`, `map_sorted_keys`, `collection_op_results`, `inline_member_generic_reified_safe_cast`, `numeric_edges`, `generic_class_key_comparable`, `hashed_generic_unsupported`, `generic_keyed_unsupported`, `go_error_identity`; `./gradlew :compiler:backend:test` PASS; `./gradlew :stdlib:checkStdlib` PASS. rt unchanged. Full gate, launcher and docs site not run / not edited (brief: the docs-site edits are in the report).
