# P-219 · A value of a type parameter given to `Any` / `Any?` keeps a typed nil pointer or a box (found in P-218)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave (found in P-218, Q567) |
| Depends on | P-218 |
| Route | major |
| Spec | `IrToGo` argument / assignment conversion to `any`; docs/dialect.md (casts: "`Int?` given to `Any` / `Any?` is the value or nil", Q103, P-203) |

## Goal
A value `t: T` given where Kotlin expects `Any` / `Any?` is Kotlin's `Any?` of it, so that a later type test or `== null` of the `Any` gives Kotlin's answer.

## Scope
- in: a value whose Kotlin type is a type parameter (`T`, `T & Any`, a legacy `T?`) widened to `Any` / `Any?` (or another type whose Go type is `any`) as an argument, a local,
  a result, a property, a collection element. Today it is the Go value itself: a `T = Int?` is the box `*int` in the `any`, a `T = String?` holding null the typed nil
  `(*string)(nil)`. `fun takeAny(a: Any) = if (a is Int) "int" else "other"`, `fun <T> anyArg(t: T) = if (t != null) takeAny(t) else "null"` prints `other` for
  `anyArg<Int?>(3)` (Kotlin `int`); `fun takeAnyN(a: Any?) = if (a is Int) "int" else if (a == null) "null" else "other"`, `fun <T> anyArgN(t: T) = takeAnyN(t)` prints
  `other` for `anyArgN<Int?>(3)` and `anyArgN<String?>(null)` (Kotlin `int`, `null`). All verified 2026-12-11 (scratch golden, P-218).
- out: the type test of a type-parameter operand itself (P-218: `rt.Erase(t)`).

## Deliverables
- `compiler/backend` (the conversion of a `T` value to an `any` target: `rt.Erase(t)` where `T` may be nullable or a box, as P-218's `erasesOperand`); golden case (output)

## Acceptance criteria
- [x] the forms above print Kotlin's result for null, a box, a class instance and another value
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
`rt.Erase` costs some 10 to 50 ns (reflection, measured in P-218); a `T` bounded by a non-null class of the program needs no conversion. Watch golden churn: generic code
passes `T` values to `println`, templates and `Any?` parameters often (some of those may already go through `rt.ToString`, which sees through a box).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `compiler/backend/.../IrToGo.kt`: a value whose Kotlin type is a type parameter that may be a box or a typed nil (P-218's `erasesOperand`: nullable or
  box-capable `T`, `T & Any`, a legacy `T?`; not a `T` bounded by a non-null class of the program) is `rt.Erase(t)` where Go's type is `any` (`TypeMapper.isGoAny`:
  `Any`, `Any?`, `Comparable<*>?`, ...): `exprAs` (arguments of user functions and constructors, locals, results, lambda results, `if` / `when` / `try` / `?:` branches,
  properties, collection literal elements, tuple literal components), `convertGo` (function adapters, `() -> T` as `() -> Any?`), `intrinsicArg` (the P-203 branch:
  `xs.add(t)`, `m["k"] = t`, `m.put(k, t)` of a `MutableList<Any?>` / `MutableMap<String, Any?>` / `Comparable<*>?` map), `ownConversion` + `widenPart` (a
  `Pair<T, Int>` widened to `Pair<Any?, Int>` is built component by component with `rt.Erase(p.First)`; `rt.WidenPair` / `rt.Widen[any]` kept the box), `callArgs` (a
  `vararg xs: Any?` element without a spread; elements were passed as `expr`). `codegen/GoCalls.kt`: a `T` given to a Go `...any` (`fmt.Sprint(t)`) goes through `exprAs`
  (`rt.Erase`). `rt` unchanged (`rt.Erase` of P-218). `println(t)` / `"$t"` were already right (`rt.ToString` sees through a box and a typed nil) and are unchanged.
- Golden changes: new `type_param_value_to_any` (the ticket's `takeAny` / `takeAnyN` forms with a box, null of a value type, null of a class, a class instance and
  another value; local, result, list literal, `add` / `set` / `put`, constructor + property set, tuple literal, tuple widening, lambda, vararg, `if` / `?:` / `when` / `try`
  branches, generic class member, legacy `T?` next to `List<T?>`, `rt.Opt` `T?`, `T : Any` via `U & Any`, function adapter, `Comparable<*>?` map and local, `T = Any?`, a
  `T` passed on as another type parameter, reassigned `Any?` local, Go `...any`, println / template unchanged, a class-bounded `T` that stays `t`; expected output written
  by hand from Kotlin's semantics). `.go` only, same output: `pair_widen_nested_components` (`rt.Widen[any](p.First)` -> `rt.Erase(p.First)`).
- Deviations from ticket/spec (+ ADR link): none. Beyond the named forms (same hole, same rule): a tuple component widened to `Any?`, a `vararg` `Any?` element and a Go
  `...any` element of a `T`.
- Findings / open questions added to docs/open-questions.md: Q567 resolved; Q568 (a box, not a `T`, given to a `vararg` `Any?` element or a Go `...any` keeps the
  box, new ticket P-221); Q569 (a `T` given to an interface of the program keeps the typed nil; `List<T : Any>` widened to `List<Any>` keeps the box of a
  `U & Any`, new ticket P-222).
- Verification (targeted only, owner rule): `./gradlew goldenTest -Pcase=type_param_value_to_any`: PASS (`go vet`, `gofmt -l` clean); `pair_widen_nested_components`
  updated with `-PupdateGolden -Pcase=`, then PASS; neighbours one by one, all PASS with no `.go` change (every golden with a generic declaration in its `.kt` or a Go
  generic in its `.go`, plus the brief's list): `box_into_comparable_star`, `casts_any_local`, `collection_fusion_inline`, `collection_literal_at_expected_type`,
  `export_defaults_unsupported`, `export_goname`, `export_throws_generic`, `export_throws_unsupported`, `export_types`, `fun_interface_sam`, `fun_interface_sam_full`,
  `generic_class_key_comparable`, `generic_keyed_unsupported`, `generic_map_lookup_elvis`, `generic_nullable_t`, `generics`, `generic_set_element`, `generics_more`,
  `generics_naming`, `generics_open`, `generics_sealed`, `generics_stdlib`, `generics_unsupported`, `go_iface_packages`, `hashed_generic_unsupported`,
  `inline_member_generic_class`, `inline_member_generic_reified_safe_cast`, `inline_nonlocal_return`, `inline_reified`, `interfaces_unsupported`, `is_type_unrelated`,
  `iterable_everyday_calls`, `iterable_print_templates`, `list_contains_equality`, `list_copy_slices_clone`, `list_index_of_equality`, `list_last_index_of_equality`,
  `mixed_map_literal`, `mutable_list_iterable_view`, `nullable_collections`, `nullable_collections_more`, `nullable_smart_cast_final_class`,
  `objects_anonymous_unsupported`, `reified_cast_primitive_operand`, `reified_casts`, `star_projection`, `star_projection_unsupported`, `stdlib_iterable_widening`,
  `suspend_basic`, `template_var_switch_edges`, `try_catch_more`, `type_param_operand_erase`, `type_switch_nullable_branch`, `user_iterable_interfaces`,
  `user_iterable_widening`, `user_iterable_widen_unsupported`, `user_iterator_widening`, `user_iterator_widen_unsupported`; `./gradlew :compiler:backend:test` PASS;
  `./gradlew :stdlib:checkStdlib` PASS. Launcher: `launcher/src` passes no type-parameter value to `Any` / `Any?` / `...any` (its generics are `Answer<T>`, `Choice<T>`,
  `SelectBuilder<T>`, `withSpinnerResult`), so its Go is unchanged (launcherSync not run); the e2e generic sources (`go_generic_structs`, `bubbletea_showcase` `Dsl.kt`)
  have none either. Full gate, e2e and docs site not run / not edited (brief: the docs-site edits are in the report).
