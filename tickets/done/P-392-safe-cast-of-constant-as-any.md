# P-392 · Safe cast of a constant upcast to `Any` is a type assertion on an untyped constant (Q925)

| Field | Value |
|---|---|
| Stage / WP | pre-beta bug fix (found in P-391) |
| Depends on | — |
| Route | major (cast codegen, P-377 site assertions) |
| Spec | Q925 in `docs/open-questions.md`; P-377 / P-384 / P-386 (`codegen/InterfaceSites.kt`, `GuaranteedCasts.kt`) |

## Goal
`(3 as Any) as? Circle`, `(3 as Any) as? Box<*>` and the other cast forms on a constant upcast to `Any` compile and give Kotlin's result (`null` / `false` / `ClassCastException`).

## Scope
- in: `as?`, `as`, `is`, `!is` and `when (x) { is T -> }` whose operand is a literal or constant expression upcast to `Any` / an interface; today `c, _ := 3.(*Circle)` (a type assertion on an untyped constant: `go vet` / `go build` fail). The operand must be converted to `any` first (`any(3).(*Circle)`, typed as Kotlin's `Int` → Go `int`), or the result decided at compile time where Kotlin's is known. `(3 as Any) as? String` already compiles: find why and use the same path.
- out: —

## Acceptance criteria
- [x] golden `cast_constant_operand` (`.kt`, `.go`, `.out`): every form above, with Int, Double, String, Boolean and `null` constants, targets a class, an interface, a star projection and `String`; `go vet` clean, output equal to Kotlin
- [x] Q925 moved to `docs/close_questions.md`, CHANGELOG `### Fixed`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note (2026-12-19)
- Summary: `x as Any` of a non-null value is the Go value of `x` itself (IrToGo `typeOperator`), so its Go type is `x`'s: an untyped constant, an `int`, a `*Point`. Three consequences, all fixed in IrToGo:
  1. The site assertion of `val a = x as? T` (P-369) and the P-377 / P-386 assertion forms took that value as the operand of `.(T)`: `3.(*Circle)`, `n.(*Circle)`. `assertOperand` converts an operand that is a constant or an upcast to `Any` of a value whose Go type is no interface (`anyUpcastValue`: through nested `as Any` / `as Any?` / implicit casts of a non-null, non-box value that is no erased type parameter; a class-bounded type parameter counts as no interface) to `any(x)`; an operand that is already `any(...)` is not wrapped twice. Used by the P-369 declaration, `siteDeclaration`, `siteCondition` and `vetOperand` (narrowing `if`, smart casts).
  2. A local or top-level property initialized by such an upcast was declared by `:=` / `var X = ...` and got the value's Go type (`val k = n as Any` was `k := n`), so every later assertion on `k` (also the type switch of `when (k)` and `when (val s = x as Any)`) and a reassignment `k = "s"` failed. `needsDeclaredType` now sees the type of the value under the upcast (`goValueType`), so the variable is `var k any = n`.
  3. The rt helpers (`rt.Is`, `rt.As`, `rt.AsOrNil`), which take an `any`, compiled, but an untyped constant there had Go's default type: `(3L as Any) is Long` was false, `(2.5f as Any) is Float` false, `3L as Int` / `(3L as Any) as Int` returned 3 (silently wrong). `typedForAny` converts an untyped constant of a type Go does not default to (`int64(3)`, `float32(2.5)`, `uint(3)`, `-3L`) in `x as Any` and in the value-operand casts of P-184 / P-352 (`rt.As[int](int64(3), "kotlin.Int")`, `2.5f as Number` is `any(float32(2.5))`); `rt.Ptr` keeps its type-argument form.
  Compile-time folding of `(3 as Any) as? Circle` was not done: the operand's static type is `Any`, the general operand rule covers every form with Kotlin's run-time answer; `(3 as Any) as? String` was already `rt.AsPtrOrNil[string](3)` (a primitive target goes through the generic helper, never the site assertion).
- Deviations: none from the ticket; scope covers non-constant operands (a local `Int`, a class instance, a smart-cast pointer, a class-bounded type parameter) and the typed-constant bug of the rt path, the same bug class (brief). `docs/dialect.md` "Casts": the `x as Any` row, a new row for the assertion on `any(x)`, the "local of type `Any`" bullet. The docs site has no page that describes these forms (checked `../gokotlinDocs/src/content/docs` read only), so no site change.
- Findings added: Q940 (`m["a"] = 3L` of a `MutableMap<String, Any>` and `ys.add(2.5f)` of a `MutableList<Any>` store an `int` / `float64`; silently wrong, pre-existing, not touched).
- Verification: `goldenTest -Pcase=cast_constant_operand` PASS (`gofmt -l` empty, `go vet` clean, output checked against Kotlin semantics by hand: no JVM Kotlin in this environment); `-Pcase=` cast_interface_site, cast_interface_site_order, cast_interface_site_unrelated, cast_narrowing_conflicting_interfaces, smart_cast_type_assertion, go_iface_to_go_class_cast, star_projection_cross_package, when_exhaustive_smartcast, bytearray_any_boundary, generic_class_nominal_type_tests, go_struct_value_to_any, iface_go_writer_direct_call, iface_nominal_type_tests, is_number_type, mutable_list_iterable_view, null_collection_into_any, reified_cast_primitive_operand, type_param_operand_erase, user_iterable_widening, cast_generic_collection, cast_inline, inline_member_generic_reified_safe_cast, inline_reified, is_type_unrelated, json_dsl, reified_casts, reified_is_folded, reified_zero_value, reified_zero_value_class, inline_vararg, pair_widen_nested_components: all PASS (no golden changed); `:compiler:backend:test` green. Full `goldenTest` not run (sentinel gate).
