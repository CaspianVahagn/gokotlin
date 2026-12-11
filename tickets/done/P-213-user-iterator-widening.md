# P-213 · A class of the program that implements `Iterator<Sq>` given as `Iterator<Shape>`: Go that does not compile (found in P-209)

| Field | Value |
|---|---|
| Stage / WP | compiler (variance, ADR-0021 follow-up), found in P-209 (Q560) |
| Depends on | P-208 |
| Route | major |
| Spec | ADR-0021, `IrToGo.exprAs` / `convertGo` (`userIterableWidens`), `rt/iterator.go` (`WidenIterable`) |

## Goal
A value of a class (or interface) of the program that implements `Iterator<Sq>`, or a stdlib `Iterator<Sq>`, where an `Iterator<Shape>` is expected is converted, as an `Iterable` is since P-208 / P-210, or reported.

## Scope
- in: `class Two : Shapes() { override fun iterator(): Iterator<Shape> = ListIt(listOf(Sq(5), Sq(6))) }` with `class ListIt<T> : Iterator<T>` (Kotlin infers
  `ListIt<Sq>`) is `cannot use NewListIt(...) (value of type *ListIt[*Sq]) as rt.Iterator[Shape] value in return statement` (vet, verified 2026-12-11). Probably an
  `rt.WidenIterator[S, T]` view (each `Next()` widened), with the element check of `elementWidenProblem`; nil for nil.
- out: `Iterable` (P-208, P-210)

## Deliverables
- `compiler/backend`, `rt/iterator.go`; golden case (output) and diagnostic case

## Acceptance criteria
- [x] the form above prints the Kotlin result; elements that `rt.Widen` cannot convert stay a diagnostic
- [x] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `rt/iterator.go`: `rt.WidenIterator[S, T](it Iterator[T]) Iterator[S]`, a view (the existing `widenedIterator` of `WidenIterable`, now also with `String()` and
  `viewSource()`): `HasNext` / `Next` are the source's, so the iteration state is shared, each element is `rt.Widen[S]` when read; nil (also a typed nil pointer) is nil;
  `Equals` / `HashCode` / `ToString` / `Unview` see the source. `compiler/backend/.../IrToGo.kt`: `userIterableElem` also answers for an `Iterator` target (a class or interface
  of the program through `Generics.supertypeOf`, generic classes included, or a stdlib `Iterator<Sq>` / `Iterator<T>`; `viewElem`), so `userIterableWidens` /
  `userIterableConv` make `rt.WidenIterator[Shape, *Sq](x)` wherever P-208 converts an `Iterable`: `exprAs` (single values, nil stays nil), `convertGo` (function type results
  and, contravariant, parameters), `widenPart` / `ownConversion` (tuple components); `elementWidenProblem` uses the same predicate, so a nested `Iterator<Iterator<Sq>>` and
  a list of such classes as `List<Iterator<Shape>>` are reported instead of panicking in `rt.Widen`; the message names `rt.WidenIterator`. `variable()`: a `var` of an
  `Iterator` type whose initializer has another Go type is declared at the `Iterator` type (as P-211 for `Iterable`), so `var u: Iterator<Shape> = ListIt(...); u = SqIt(2)`
  and `var same: Iterator<Sq> = SqIt(1); same = ListIt(...)` (a vet error before) compile; the P-211 read of the smart cast of such a variable where its own type is expected
  is the variable itself for an `Iterator` too.
- Golden changes: new `user_iterator_widening` (the ticket's `Two : Shapes()` with `ListIt(listOf(Sq(5), Sq(6)))`, a `for` over it; arguments of a class, a generic class, a
  stdlib `Iterator<Sq>`, an interface extending `Iterator<Sq>`; the view sharing state with the source; nullable values null and not null; a reassigned `var`; `var`s whose first
  value is another class; an `if` branch; `Iterator<T : Shape>` and `ListIt<T>` in generic functions; `Iterator<Int>` as `Iterator<Any>` / `Iterator<Int?>`; a lambda result, a
  function-type result and parameter; tuple components (literal and through a generic function); a list literal element; output checked against Kotlin's semantics by hand);
  new diagnostic `user_iterator_widen_unsupported` (boxes into `Any?`, tuples, nested iterators, `Iterator<T>` as `Iterator<Any?>`, a function-type result, a tuple component,
  a list of such classes; `.err` from the compiler output, reviewed). Existing goldens unchanged. rt: table tests `TestWidenIterator`, `TestWidenIteratorBoxes`,
  `TestWidenIteratorNil`, `TestWidenIteratorIsAView` (shared state, `Equals` both orders, `HashCode`, `ToString`, `String`, `Unview`).
- Deviations from ticket/spec (+ ADR link): none against the acceptance criteria. Beyond the named form: the `var` declared at its `Iterator` type (a vet error of the same
  family, needed to assign a view to a `var` whose first value is a class). Not converted (pre-existing diagnostics, Q563): type tests / smart casts of an `Iterator` value
  to a class (`TypeMapper.isInterface` has no `Iterator`, so `rt.Unview` is not needed yet), `println` / `==` of an `Iterator` value; `list.iterator()` has no Go mapping yet.
- Findings / open questions added to docs/open-questions.md: Q560 resolved; Q563.
- Verification (targeted only, owner rule; one run for P-212 and P-213): `./gradlew goldenTest -Pcase=` each new case (`nullable_smart_cast_final_class`,
  `user_iterator_widening`, `user_iterator_widen_unsupported`) and the changed `template_var_switch_edges` (.go only): PASS; neighbours one by one, all PASS, no `.go` changed:
  `user_iterable_interfaces`, `user_iterable_widening`, `user_iterable_widen_unsupported`, `stdlib_iterable_widening`, `iterators`, `iterators_unsupported`, `iterable_values`,
  `pair_collection_components`, `sequences_types`, `casts`, `casts_any_local`, `casts_cce`, `casts_unsupported`, `smart_casts_p13`, `sealed`, `sealed_missing`, `sealed_open`,
  `nested_sealed`, `generics_sealed`, `data_object_sealed`, `expr_when`, `when_basic`, `when_subjectless`, `readable_val_if_when`, `pairs_variance`,
  `type_test_of_comparable_star`, `inline_member_generic_class`, `inline_member_generic_reified_safe_cast`, `inline_reified`, `is_type_unrelated`,
  `reified_cast_primitive_operand`, `reified_casts`, `generic_nullable_t`, `nullable_collections`, `nullable_collections_more`, `not_null_assert_redundant`,
  `eq_computed_nullable`, `pair_widen_nullable_component`, `list_copy_slices_clone`, `classes_basic`, `generics_open`, `interfaces`, `interfaces_props`, `nullability`,
  `nullability_npe`, `scope_fns`, `scope_fns_class`, `scope_fns_nested`, `go_iface_result`, `go_iface_open`, `go_nullable_param`, `array_filter_not_null`, `nullable_arrays`,
  `function_type_widening`, `generics_list_widening`, `collection_widen_unsupported`; `./gradlew :compiler:backend:test` PASS;
  `(cd rt && test -z "$(gofmt -l .)" && go vet ./... && go test ./...)` clean / PASS. Full gate, e2e, launcher and docs site not run / not edited (brief: the docs-site
  edits are in the report). Launcher: no `Iterator<`, `is T?`, `x is T || x == null` or `null, is T` in `launcher/src`, so its generated Go is not expected to change.
