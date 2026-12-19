# P-393 · Constant of a non-default type written into an `Any` collection element keeps its Kotlin type (Q940)

| Field | Value |
|---|---|
| Stage / WP | S9 hardening (before beta) |
| Depends on | P-392 |
| Route | major |
| Spec | docs/dialect.md#casts |

## Goal
A constant whose Kotlin type is not a Go default (`3L`, `2.5f`, `3u`, ...) written into an `Any` element of a mutable collection holds its Kotlin type, so `is Long` / `is Float` answer as Kotlin does.

## Scope
- in: `m["a"] = 3L` / `m.put("a", 3L)` of `MutableMap<K, Any>` (and `Any?`), `ys.add(2.5f)` / `ys[i] = 2.5f` / `ys += 3L` of `MutableList<Any>` / `MutableSet<Any>`, `addAll(listOf(...))` if it takes the same path; audit every other write intrinsic that stores a value into an `any` slot (array set of `Array<Any>`, `StringBuilder.append(Any)` does not matter: no type test). Reuse P-392's `typedForAny` / the `exprAs` expected-type conversion rather than a new rule.
- out: anything P-392 already covers (`listOf<Any>(3L)`, `Pair`, `Any` arguments, lambda results are typed).

## Deliverables
- `compiler/backend/.../IrToGo.kt` (or the intrinsic emitters): the conversion at the write site
- `tests/golden/any_element_constant_type/` (new): `.kt` / `.go` / `.out`

## Acceptance criteria
- [x] `m["a"] = 3L; m["a"] is Long` true, `is Int` false; `ys.add(2.5f); ys[0] is Float` true; same for `UInt`, `Short`, `Byte`, negative constants; Int / Double / String / Char / Boolean unchanged (no conversion noise)
- [x] golden `any_element_constant_type` green; no other golden `.go` changes without a stated reason
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Q940 row in docs/open-questions.md. Silently wrong today, so before beta.

## Completion note (2026-12-19)
- Summary: one fix point for every `@GoIntrinsic` write (and read) of a collection element: in `expandIntrinsic`'s holes (IrToGo), an argument whose parameter is a type parameter that the call instantiates with a Go `any` (`MutableList<Any>`, `MutableMap<String, Any?>`, `List<Number>`, `MutableMap<String, Comparable<*>>`) goes through P-392's `typedForAny` (`anyElement`): an untyped Go constant of a Kotlin type that Go does not default to is converted to its Go type (`m["a"] = int64(3)`, `ys = append(ys, float32(2.5))`, `uint(3)`, `int64(-3)`); a Go default type (Int, Double, String, Char, Boolean), a typed value (a `Long` local, `const val BIG = 5L`, `3.toShort()`) and every other parameter are unchanged. That covers `m[k] = v`, `put`, `getOrPut`, `add`, `+=`, `xs[i] = v`, `add(i, v)`, `List.plus` (inline stdlib functions end in the same members). Go infers no `any` from a typed `int64`, so where the template passes such an argument to a function of a Go package (`slices.Insert`, `rt.ListContains`, `rt.ListIndexOf`, `rt.GetOrDefault`) it is `any(int64(3))`: the template parser (IntrinsicCodegen) reads a placeholder that is a direct argument of a `pkg.Name(...)` call through the new `IntrinsicHoles.packageCallArgs` (default: `args`); builtins (`append`), indexes, methods, composite literals and explicit instantiations take the plain value. Side effect, same bug class: `3L in ys`, `ys.indexOf(3L)`, `ys.contains(2.5f)` and `m.getOrDefault(k, 9L)` of an `Any` collection now find / return the `Long` (they compared or returned an `int`). Array element writes (`a[0] = 3L` of an `Array<Any?>`), `listOf<Any>(3L)`, `addAll(listOf(8L, 9))` and a member of a user generic class (`Holder<Any>.put(3L)`) were already typed and are unchanged. A `Set<Any>` / `Map<Any, V>` is rejected before (P-18 key rule), so there is no set write to fix.
- Deviations: none. `docs/dialect.md` "Casts": one row. The docs site (`../gokotlinDocs`) is outside the work tree of this run; P-392 found no site page for these forms, so no site change.
- Findings added: Q945 (pre-existing, build failure, not touched): a typed non-interface value given where a Go generic function infers `any` from another argument does not build: the user generic `fun <T> addTo(xs: MutableList<T>, v: T)` as `addTo(xs, l)` / `addTo(xs, 4L)` with `xs: MutableList<Any>` (`typeArguments` drops the Go type arguments), and in templates `xs.add(0, l)`, `l in xs`, `m.getOrDefault(k, l)` of a `Long` local `l`.
- Verification: `goldenTest -Pcase=any_element_constant_type` PASS (gofmt, vet, golden `.go`, stdout; expected output checked by hand against Kotlin semantics, no JVM Kotlin here); `-Pcase=` for every golden whose Go has an `any` collection or whose Kotlin has `Any` / `Number` / `Comparable<*>` and a Long / Float / unsigned / Short / Byte constant (47 cases: box_into_comparable_star, bytearray_any_boundary, cast_constant_operand, cast_generic_collection, cast_interface_site_order, casts, collection_fusion, collection_literal_at_expected_type, comparable_typed_constants, enum_init_leftovers, function_list_widen, function_value_invoke_args, generic_class_nominal_type_tests, generics, generics_list_widening, go_error_sentinel_equality, go_spread_vararg_any, go_struct_value_to_any, header_library, iface_nominal_type_tests, inline_member_generic_reified_safe_cast, inline_pair_destructure, inline_vararg, is_number_type, list_read_eval_order, map_nullable_value_from_tuple, mixed_map_literal, nil_slice_copies, null_collection_into_any, numeric_edges, pair_equals_widened, pair_results_destructure_scopes, pair_widen_nested_components, readable_go_polish, slog_pair_warning, stdlib_iterable_widening, template_var_switch_edges, type_param_into_iface, type_param_nonscalar_box_into_iface, type_param_value_to_any, type_switch_nullable_branch, type_test_of_comparable_star, unsigned_more, user_iterable_widening, vararg_any_box, vararg_eval_order, vararg_spread_widen) all PASS, no golden `.go` changed; `:compiler:backend:test` green (new `IntrinsicPackageCallTest`). Full `goldenTest`, e2e and goktmark not run (sentinel gate).
