# P-211 · Three codegen edges found in P-207/P-208: template of `Comparable<*>`, `var` declared as `rt.SliceIterable`, type switch on a smart-cast final class

| Field | Value |
|---|---|
| Stage / WP | genki findings wave (found in P-207/P-208) |
| Depends on | P-207, P-208 |
| Route | major |
| Spec | docs/dialect.md (string templates, generics/variance, when) |

## Goal
Each of the three forms below either gives Kotlin's result or a `.kt:line:col` diagnostic; none is Go that `go vet` / the compiler rejects.

## Scope
- in:
  1. `"$v"` with `v: Comparable<*>` (Go `any`) is `unsupported: value of type kotlin.Comparable in a string template`; it should print like an `Any` (`rt.ToString`).
  2. `var v: Iterable<Shape> = listOf(...)` is declared `v := rt.SliceIterable[Shape](...)` (the `upcast` check in `variable()`), so a later `v = <other Iterable>` (a user class, `rt.WidenIterable`) is a Go type error. Also check `var v: Iterable<Int> = listOf(1); v = Countdown(3)`. The `var` must be declared at its Kotlin type (`rt.Iterable[Shape]`).
  3. A `when` type switch whose subject Kotlin has smart cast to a final class, with an unrelated `is` branch, is a vet error (`_t4 (variable of type *Bag) is not an interface`): switch on the declared (interface) type, or fold the branches statically.
- out: P-209, P-210.

## Acceptance criteria
- [ ] One golden per form (or one golden with all three), output checked by hand against Kotlin.
- [ ] Neighbour goldens for templates, `var` declarations of interface types, and `when` type switches pass.
- [ ] Definition of Done (CLAUDE.md).

## Notes
Reported in the P-207/P-208 completion notes ("Noticed, not touched").

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `compiler/backend/.../IrToGo.kt`. 1: `templateParts` prints every value whose Go type is `any` (`TypeMapper.isGoAny`: `Comparable<*>`, `Comparable<*>?`, `Any?`)
  with `rt.ToString` (nil is `null`), was `value of type kotlin.Comparable in a string template` (and `nullable value kotlin.Any? ...`). 2: `variable()` declares a `var` of
  an `Iterable` type whose initializer has another Go type at its Kotlin type (`var it rt.Iterable[Shape] = rt.SliceIterable[Shape](...)`), so `it = Bag(...)` /
  `ints = Countdown(3)` compile; `exprAs` reads the smart cast of an `Iterable` variable (after `v = listOf(...)` Kotlin reads it as the `List`, was `implicit cast from
  Iterable to List` reported) as the variable itself where its own Go type is expected (`Total(v)`). 3: `typeSwitchStmt` switches on a subject that is no Go interface as one
  (`switchOperand`): `any(_t1)` for a final class that Kotlin smart cast the subject to, `rt.IfaceOrNil[any](s)` for a nullable one (null matches no case), `rt.AnyOrNil(x)` for
  a box (`when (x: Int?) { is Int -> }` was the same vet error).
- Golden changes: new `template_var_switch_edges` (the three forms: templates of `Comparable<*>`, `Comparable<*>?` present and missing, `Any?` null and not null, elements of a
  mixed list; the `var` with a list, a class, another list, `var ints: Iterable<Int> = listOf(1); ints = Countdown(3)`, a nullable `var` set to null; type switches on a subject smart
  cast to a final class with an unrelated `is` branch, on a nullable final class, on a box; an `if` narrowing inside a smart cast; output checked against Kotlin's semantics by
  hand). `user_iterable_widening.go`: `total(v)` after `v = bag` is `Total(v)` (was the view of the cast-back class, same result).
- Deviations from ticket/spec (+ ADR link): none. Beyond the named forms: `Any?` in a template (same predicate), the read of the smart cast after `v = listOf(...)` (needed to
  use the reassigned `var`), the type switch on a nullable final class and on a box (same vet error).
- Findings / open questions added to docs/open-questions.md: Q559 (the smart cast of a nullable interface to a nullable final class is a plain type assertion that panics
  on null, new ticket P-212).
- Verification (targeted only, owner rule; one run for P-209..P-211): `./gradlew goldenTest -Pcase=` each new case (`user_iterable_interfaces`, `stdlib_iterable_widening`, `template_var_switch_edges`) and each changed one (`user_iterable_widening` (.go/.kt/.out), `user_iterable_widen_unsupported`, `collection_widen_unsupported` (.kt/.err)): PASS; neighbours one by one, all PASS, no `.go` changed: `type_test_of_comparable_star`, `box_into_comparable_star`, `function_collection_adapters`, `iterable_values`, `collections_iter`, `iterators`, `iterators_unsupported`, `templates`, `intrinsic_template`, `when_basic`, `when_subjectless`, `expr_when`, `casts`, `casts_any_local`, `casts_cce`, `casts_unsupported`, `smart_casts_p13`, `pair_collection_components`, `pair_map_widen_unsupported`, `sequences_types`, `readable_val_if_when`, `sealed`, `nested_sealed`, `sealed_open`, `generics_sealed`, `data_object_sealed`, `mixed_map_literal`, `value_class_require`, `generic_map_lookup_elvis`, `collection_op_results`, `nullable_arrays`, `string_index_char`, `numeric_edges`, `pair_widen_nested_components`, `codegen_papercuts`, `go_iface_result`, `go_tuples`, `result`, `generics_open`, `reified_casts`, `inline_member_generic_reified_safe_cast`, `classes_basic`, `interfaces`, `interfaces_props`, `interfaces_unsupported`, `fun_interface_sam`, `fun_interface_sam_full`, `generics`, `generics_more`, `generics_list_widening`, `function_type_widening`, `list_function_widen_unsupported`, `list_function_box_widen_unsupported`, `star_projection`, `star_projection_unsupported`, `classes_unsupported`; `./gradlew :compiler:backend:test` PASS; `./gradlew :stdlib:checkStdlib` PASS. rt unchanged. Full gate, e2e, launcher and docs site not run / not edited (brief: the docs-site edits are in the report).
