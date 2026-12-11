# P-210 · `Iterable<Sq>` (a value of the stdlib type) given as `Iterable<Shape>` could be the view `rt.WidenIterable` (found in P-208)

| Field | Value |
|---|---|
| Stage / WP | compiler (variance, ADR-0021 follow-up), found in P-208 |
| Depends on | P-208 |
| Route | major |
| Spec | ADR-0021, Q124, `IrToGo.exprAs` (the P-201 `Iterable` branch), `convertGo` (`collectionHole`), `rt.WidenIterable` |

## Goal
A value typed `Iterable<Sq>` (or `Iterable<T>` with `T : Shape`) that goes where an `Iterable<Shape>` is expected is converted, as a class of the program that implements `Iterable<Sq>` is since P-208.

## Scope
- in: `fun f(xs: Iterable<Sq>): Iterable<Shape> = xs`, `() -> Iterable<Sq>` as `() -> Iterable<Shape>` (reported since P-201: `an Iterable<Sq> as Iterable<Shape> (the Go types differ ...)`), and the same with `Iterable<T>` of a type parameter (reported since P-208). P-208 added `rt.WidenIterable[S, T]` (a view, `rt.Widen` per element, nil for nil, equals / hashCode / toString of the source, `rt.Unview` for type tests); the element check is `IrToGo.elementWidenProblem`, for a type parameter `typeParamWidens`.
- out: a `Set` as an `Iterable` (a Go map, P-201: reported)

## Deliverables
- `compiler/backend` (`exprAs`, `convertGo`); goldens `collection_widen_unsupported` / `user_iterable_widen_unsupported` lose those lines, a golden with the output

## Acceptance criteria
- [ ] the forms above print the Kotlin result; elements that `rt.Widen` cannot convert stay a diagnostic
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `compiler/backend/.../IrToGo.kt`: `userIterableElem` also takes a value of the stdlib `Iterable<Sq>` (its own element type), so `userIterableWidens` /
  `userIterableConv` make `rt.WidenIterable[Shape, *Sq](xs)` (`rt.WidenIterable[Shape, T]` for `Iterable<T>` with `T : Shape`) wherever P-208 converts a class of the program:
  `exprAs` (a single value, nullable: nil stays nil), `convertGo` (results and parameters of function types), `widenPart` (a tuple component; `tupleCollectionProblem` no longer
  reports such a component). Elements that `rt.Widen` cannot convert stay a diagnostic (`elementWidenProblem`: boxes into `Any?`, tuples, `Iterable`s of other elements, a `T`
  whose bound is nullable), with the message `an Iterable<Int?> as Iterable<Any?>: rt.WidenIterable cannot convert each Int? to Any? (...)`. The P-201 branch of `exprAs` that
  reported every `Iterable` of other elements became unreachable and is removed.
- Golden changes: new `stdlib_iterable_widening` (the ticket's `f`, `() -> Iterable<Sq>` as `() -> Iterable<Shape>`, nullable values and results null and not null, a function-type
  parameter, `Iterable<T>` single and in a function type, `Iterable<T : Any>` as `Iterable<Any>`, `Iterable<Int>` as `Iterable<Any>` / `Iterable<Int?>`, tuple components (literal and
  `widenPair`), the view over a class seeing a later `add`, `is Bag` through the view, `toString` / `==` of the source, a local, an `if` branch, a lambda result, a `var`; output
  checked against Kotlin's semantics by hand); `collection_widen_unsupported` loses the two `Iterable<Sq>` as `Iterable<Shape>` lines (source and `.err`);
  `user_iterable_widen_unsupported` loses `iterableOfT` / `iterableOfTLater` and gains the stdlib forms that stay reported (boxes, pairs, nested iterables, a box in a function type,
  `Iterable<T>` as `Iterable<Any?>`); `.err` files from the compiler output, reviewed.
- Deviations from ticket/spec (+ ADR link): none. Beyond the named forms: a tuple component (`Pair<Iterable<Sq>, Int>` as `Pair<Iterable<Shape>, Int>`), which P-208 converts
  for a class.
- Findings / open questions added to docs/open-questions.md: Q557 resolved.
- Verification (targeted only, owner rule; one run for P-209..P-211): `./gradlew goldenTest -Pcase=` each new case (`user_iterable_interfaces`, `stdlib_iterable_widening`, `template_var_switch_edges`) and each changed one (`user_iterable_widening` (.go/.kt/.out), `user_iterable_widen_unsupported`, `collection_widen_unsupported` (.kt/.err)): PASS; neighbours one by one, all PASS, no `.go` changed: `type_test_of_comparable_star`, `box_into_comparable_star`, `function_collection_adapters`, `iterable_values`, `collections_iter`, `iterators`, `iterators_unsupported`, `templates`, `intrinsic_template`, `when_basic`, `when_subjectless`, `expr_when`, `casts`, `casts_any_local`, `casts_cce`, `casts_unsupported`, `smart_casts_p13`, `pair_collection_components`, `pair_map_widen_unsupported`, `sequences_types`, `readable_val_if_when`, `sealed`, `nested_sealed`, `sealed_open`, `generics_sealed`, `data_object_sealed`, `mixed_map_literal`, `value_class_require`, `generic_map_lookup_elvis`, `collection_op_results`, `nullable_arrays`, `string_index_char`, `numeric_edges`, `pair_widen_nested_components`, `codegen_papercuts`, `go_iface_result`, `go_tuples`, `result`, `generics_open`, `reified_casts`, `inline_member_generic_reified_safe_cast`, `classes_basic`, `interfaces`, `interfaces_props`, `interfaces_unsupported`, `fun_interface_sam`, `fun_interface_sam_full`, `generics`, `generics_more`, `generics_list_widening`, `function_type_widening`, `list_function_widen_unsupported`, `list_function_box_widen_unsupported`, `star_projection`, `star_projection_unsupported`, `classes_unsupported`; `./gradlew :compiler:backend:test` PASS; `./gradlew :stdlib:checkStdlib` PASS. rt unchanged. Full gate, e2e, launcher and docs site not run / not edited (brief: the docs-site edits are in the report).
