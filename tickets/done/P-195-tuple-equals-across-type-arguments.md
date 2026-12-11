# P-195 · `==` of a Pair and its widened copy is `false` (found in P-192)

| Field | Value |
|---|---|
| Stage / WP | rt (tuples, S3-27 / D20 follow-up), found in P-192 |
| Depends on | P-192 |
| Route | major |
| Spec | ADR-0007 (Pair / Triple in rt), D20 (equals), `rt/tuples.go` `(*Pair).Equals` |

## Goal
Two tuples with equal components are `==` whatever Go type arguments they have, as in Kotlin.

## Scope
- in: `rt.Pair.Equals` / `rt.Triple.Equals` assert `other.(*Pair[A, B])` of the same type arguments: a `Pair<Int?, String>` and the same pair widened to `Pair<Any?, Any>` (a `*rt.Pair[any, any]`, P-192) are not equal in Go, Kotlin says `true`; the same for `Pair<Int, String>` against `Pair<Any, Any>(1, "a")` and for a tuple read back as `Any`
- in: `hashCode` stays consistent with the new `equals` (components hashed as values: `HashAny` of the value, also for a box)
- out: —

## Deliverables
- `rt/tuples.go` + table tests; golden case

## Acceptance criteria
- [x] this prints `true` and `true`:
  ```kotlin
  fun anyOf(p: Pair<Int?, String>): Pair<Any?, Any> = p
  fun main() {
      val p = Pair<Int?, String>(5, "five")
      val q: Any = anyOf(p)
      println(p == q)
      println(p.hashCode() == q.hashCode())
  }
  ```
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Verified in P-192 (Q541): prints `false` today. A box component (`*int`) and its value (`int` in an `any`) must compare equal: compare through the value of a box (`rt.Equals` of the dereferenced pointer for a box of a value type), not the pointer. The marker methods `isPair` / `isTriple` already find a tuple of any type arguments; a method that returns the components as `[]any` would let `Equals` compare across type arguments.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: the acceptance program prints `true` and `true`. `rt/tuples.go`: `(*Pair).Equals` / `(*Triple).Equals` accept a tuple of any type arguments through an unexported `parts()` method (the components as `any`) and compare each component with `rt.Equals`; `HashAny` hashes a box (`*int` of `Int?`) as its value. `rt/equals.go`: `rt.Equals` compares a box of a value type with the value itself (`unbox`), so a box component equals the value in the widened copy (`rt.AnyOrNil`, P-192), and an `Int?` equals an `Any` holding the same Int; a box and a value of another type (`Int?` 1 and `Long` 1) stay unequal, as in Kotlin. Backend (`IrToGo.kt`): `p.hashCode()` / `p.equals(q)` of a `Pair` / `Triple` (fake overrides of `Any`'s members) were `call to kotlin.Pair.hashCode has no Go mapping`: they are `rt.HashCode(p)` / `rt.Equals(p, q)` like the members of a collection; `n == x` of an `Int?` and an `Any` / `Any?` was `rt.EqVal(n, x)` (a vet error) or a diagnostic: it is `rt.Equals(n, x)` (`boxedEquality`).
- Golden changes: new `pair_equals_widened` (the acceptance program, `q == p`, `equals`, `!=`, Kotlin's hash value 3143501 of `Pair<Int?, String>(5, "five")`, `Pair<Int, String>` against `Pair<Any, Any>` with an Int and with a Long, a null box, a `Triple` and its widened copy, a Pair against a Triple, `Int?` against `Any` / `Any?`; output checked against Kotlin's semantics by hand). rt table tests: `TestPairEquals` (13 new rows across type arguments), `TestPairHashCodeAcrossTypeArguments` (new), `TestEquals` (6 new rows: box and value). Existing goldens unchanged.
- Deviations from ticket/spec (+ ADR link): the `rt.Equals` change is general (any `==` that reaches `rt.Equals` with a box and a value), not tuple-only: it is what Kotlin's `equals` of a boxed value says, and `rt.HashCode` already hashed a box as its value. The `hashCode` / `equals` mapping of a tuple's fake overrides and the `Int? == Any` codegen were needed by the acceptance program and the golden.
- Findings / open questions added to docs/open-questions.md: Q541 resolved.
- Verification (one run for P-194, P-195, P-196): `./gradlew goldenTest -Pcase=` each new case (`map_nullable_value_from_tuple`, `pair_equals_widened`, `pair_map_widen_unsupported`, `list_function_box_widen_unsupported`, `function_list_widen`, `pair_collection_components`): PASS; the 71 existing cases that use map literals, `rt.Equals` / hashed collections, tuples or list / function widening (`array_api`, `codegen_papercuts`, `collection_op_results`, `collections_hidden_helper`, `collections_iter`, `collections_map_set`, `collections_unsupported`, `collection_transforms`, `concurrent_sync`, `data_class`, `data_class_collections`, `data_object_sealed`, `destructuring`, `enums`, `equality`, `everyday_calls`, `expression_body_unit_inline`, `function_type_widening`, `generic_class_key_comparable`, `generic_keyed_unsupported`, `generic_map_lookup_elvis`, `generic_nullable_t`, `generics`, `generic_set_element`, `generics_list_widening`, `generics_stdlib`, `go_error_identity`, `go_func_field_reads`, `go_iface_result`, `go_result_tuple`, `go_struct_embedding`, `go_tuples`, `hashed_collections_usage`, `hashed_generic_unsupported`, `http_dsl_server`, `iterable_values`, `lambdas_refs`, `list_contains_all_equality`, `list_contains_equality`, `list_function_widen_unsupported`, `list_index_of_equality`, `list_last_index_of_equality`, `list_plus_list`, `list_remove_equality`, `map_custom_equals`, `map_data_class_keys`, `map_iteration_api`, `map_lookup_no_rt`, `map_sorted_keys`, `mixed_map_literal`, `nullability`, `nullable_collections`, `nullable_collections_more`, `pair_list_widen_unsupported`, `pairs`, `pairs_variance`, `pair_transforms`, `pair_widen_nested_components`, `pair_widen_nullable_component`, `print_mutable_collections`, `sequences_basic`, `set_custom_equals`, `set_of_lists`, `star_projection`, `stdlib_gaps_genki2`, `test_assertions`, `unsigned_basics`, `unsigned_more`, `value_class`, `widen_nullable_primitive_list`, `widen_nullable_primitive_map`): all PASS, unchanged; `./gradlew :compiler:backend:test` green; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` clean / ok. Full gate not run (owner rule: targeted verification only). Docs site not edited here (shared with parallel agents): the edits to apply are in the report.
