# P-208 · A class of the user's code that implements `Iterable<Sq>`, given as `Iterable<Shape>`: Go that does not compile (found in P-201)

| Field | Value |
|---|---|
| Stage / WP | compiler (variance, ADR-0021 follow-up), found in P-201 |
| Depends on | P-201 |
| Route | major |
| Spec | ADR-0021 (variance), Q124 (`Iterable<T>` is `rt.Iterable[T]`), `IrToGo.exprAs` / `convertGo` / `collectionHole` |

## Goal
A user class implementing `Iterable<Sq>` that goes where an `Iterable<Shape>` is expected is converted or a gokotlin diagnostic, never a vet error.

## Scope
- in: `class Bag(...) : Iterable<Sq>`, `fun asShapes(b: Bag): Iterable<Shape> = b` is today `cannot use b (variable of type *Bag) as rt.Iterable[Shape] value in return statement: *Bag does not implement rt.Iterable[Shape] (wrong type for method Iterator)` (verified 2026-12-11). The same inside a function type (`() -> Bag` as `() -> Iterable<Shape>`). P-201's checks cover the collections of the stdlib only (`collectionHole`); a user class is no collection there.
- in: a list / Iterable whose element type mentions a type parameter, used at another Go element type inside a function type (`fun <T : Shape> f(g: () -> List<T>): () -> List<Shape> = g`): P-201 reports it, the conversion (`rt.WidenList`) could be made.
- out: an `Iterable` of the stdlib (P-201: reported)

## Deliverables
- `compiler/backend` (`exprAs`, `convertGo`); golden case (output or diagnostic)

## Acceptance criteria
- [ ] both forms above are a diagnostic with `.kt:line:col` or print the Kotlin result (an `rt` adapter `rt.WidenIterable[Shape](b)` would make it work)
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `rt/iterator.go`: `rt.WidenIterable[S, T](xs Iterable[T]) Iterable[S]`, a view (each `Iterator()` asks `xs` for a new iterator, each element is `rt.Widen[S]` when
  it is read; a nil `xs`, also a typed nil pointer, is nil; `String()` is the toString of `xs`), and `rt.Unview(v)` (the object a view stands for). `rt/equals.go`: `unOpt`
  also sees through a view, so `rt.Equals` (both orders), `rt.HashCode`, `rt.HashAny`, `rt.ToString` are those of the class. `compiler/backend/.../IrToGo.kt`:
  `userIterableElem` (the `Iterable<X>` supertype of a class of the program, through `Generics.supertypeOf`: generic classes and superclasses too), `userIterableWidens`
  (the Go element types differ) and `userIterableConv` (`rt.WidenIterable[Shape, *Sq](b)`, explicit type arguments so a type parameter operand works too) are used in
  `exprAs` (before the nil interface `rt.IfaceOrNil`, which was a vet error for a `Bag?`), in `convertGo` (results and, contravariant, parameters of function types) and in
  `widenPart` / `ownConversion` (a tuple component). Elements that `rt.Widen` cannot convert (`elementWidenProblem`, shared with `listElementProblem`: a box into an `Any?`,
  tuples, functions, collections of another Go type, and now a user iterable of other elements) and an interface of the program that extends `Iterable` (its Go interface has no
  `Iterator`, Q556) are diagnostics. A `List<Bag>` as `List<Iterable<Shape>>` (was a panic in `rt.Widen`) is reported through the same predicate. Type tests: a type
  test, cast, smart cast, comma-ok narrowing or type switch whose operand is an `Iterable` and whose target is a class or interface of the program asserts on
  `rt.Unview(x)` (`unview`), so `shapes is Bag`, `when (shapes) { is Bag -> }` and Kotlin's smart cast after `v = bag` (`v.add(...)`) see the class, not the view.
  Type parameters (the ticket's second item): `listConv` converts a `List<T>` of a type parameter of the declaration with `rt.WidenList` when `rt.Widen` converts every `T`
  (`typeParamWidens`: the target element is an interface or open class of the program, or `Any` when the bounds of `T` are not nullable; otherwise a `*int` would stay a box),
  and reports otherwise; the same holds for a single value (`typeParamListWidens`, `iterableOf`: `List<T>` as `List<Shape>` / `Iterable<Shape>` was a vet error, and
  `List<T>` as `Iterable<Any?>` an unchecked `rt.WidenList`). `Iterable<T>`, `Set<T>`, `Map<K, T>` of a type parameter as the same collection of `Shape` (single value and in a
  function type) were vet errors and are diagnostics now (`typeParamHole`), like their concrete forms (P-201).
- Golden changes: new `user_iterable_widening` (the ticket's `asShapes` and `() -> Bag`, the view seeing a later `add` and iterating twice, argument / local / reassigned `var`
  and the smart cast after it, `toString` / `==` both orders, `is` / `!is` / `as?` / narrowing / `when` / `as` with `ClassCastException` of the `Iterable`, nullable results
  null and not null, a function-type parameter, a generic class (also inside a generic function, `rt.WidenIterable[Shape, T]`), a subclass, an open class value, `Iterable<Int>`
  as `Iterable<Any>` and as `Iterable<Int?>`, tuple components (literal and `widenPair`), a lambda result, an `if` branch, a list literal of such classes; the type-parameter
  lists: `() -> List<T>` as `() -> List<Shape>` / `() -> Iterable<Shape>`, `List<T>` / `MutableList<T>` as `List<Shape>`, `List<T>` as `Iterable<Shape>`, `List<T : Any>` as
  `List<Any>`; output checked against Kotlin's semantics by hand); new diagnostic `user_iterable_widen_unsupported` (boxes, tuples and user iterables as elements, in a function
  type too, an interface that extends `Iterable`, lists of user iterables, `List<T>` as `List<Any?>`, `Iterable<T>` / `Set<T>` / `Map<String, T>` as their `Shape` forms, single
  and in a function type, a list of `Pair<T, Int>`; `.err` from the compiler output, reviewed). Existing goldens unchanged. rt: table tests `TestWidenIterable`,
  `TestWidenIterableBoxes`, `TestWidenIterableNil`, `TestWidenIterableIsAView` (view, `Equals` both orders, `HashCode`, `ToString`, `String`), `TestUnview`.
- Deviations from ticket/spec (+ ADR link): none against the acceptance criteria. Beyond the named forms, in the same family: the single-value forms of a collection of a type
  parameter (vet errors before), a list of user iterables as list elements (panic before), the type tests of the view (`rt.Unview`) and its equals / hashCode / toString, which a
  wrapper would otherwise change. Limits (Q558): identity (`shapes === bag` is false) and a type test of the view through an `Any`. An interface of the program that extends
  `Iterable` is reported (pre-existing vet error of its own, Q556, P-209). The stdlib `Iterable<Sq>` as `Iterable<Shape>` stays reported as the ticket says (P-210).
- Findings / open questions added to docs/open-questions.md: Q555 resolved; Q556 (interface extending `Iterable`, new ticket P-209), Q557 (stdlib `Iterable` could use
  `rt.WidenIterable`, new ticket P-210), Q558 (view identity, accepted limit).
- Verification: (targeted only, owner rule; one run for P-207 and P-208) `./gradlew goldenTest -Pcase=` each new case (`type_test_of_comparable_star`,
  `user_iterable_widening`, `user_iterable_widen_unsupported`): PASS; neighbours one by one, all PASS, no `.go` changed: `box_into_comparable_star`, `function_collection_adapters`,
  `collection_widen_unsupported`, `collection_literal_at_expected_type`, `iterable_values`, `collections_iter`, `inline_member_generic_reified_safe_cast`, `reified_casts`,
  `reified_cast_primitive_operand`, `generics`, `star_projection`, `casts`, `casts_any_local`, `casts_cce`, `casts_unsupported`, `inline_reified`, `is_type_unrelated`,
  `smart_casts_p13`, `when_basic`, `when_subjectless`, `iterators`, `sequences_types`, `pair_collection_components`, and every other golden whose source has a generic
  declaration, `Iterable`, `Comparable` or `widen` (52 more: `array_api_2`, `collection_fusion_inline`, `export_*` (5), `function_list_widen`, `function_type_widening`,
  `fun_interface_sam`, `generic_class_key_comparable`, `generic_keyed_unsupported`, `generic_map_lookup_elvis`, `generic_nullable_t`, `generic_set_element`,
  `generics_list_widening`, `generics_more`, `generics_naming`, `generics_open`, `generics_sealed`, `generics_stdlib`, `generics_unsupported`, `go_generics_slices`,
  `go_iface_packages`, `hashed_generic_unsupported`, `inline_member_generic_class`, `inline_nonlocal_return`, `interfaces_unsupported`, `iterators_unsupported`,
  `list_contains_equality`, `list_copy_slices_clone`, `list_function_widen_unsupported`, `list_index_of_equality`, `list_last_index_of_equality`, `list_plus_list`,
  `nullable_collections_more`, `numeric_members`, `objects_anonymous_unsupported`, `operators`, `pair_equals_widened`, `pair_map_widen_unsupported`,
  `pair_widen_nested_components`, `pair_widen_nullable_component`, `set_operations`, `sort_descending`, `star_projection_unsupported`, `string_compare`, `suspend_basic`,
  `try_catch_more`); `./gradlew :compiler:backend:test` PASS; `./gradlew :stdlib:checkStdlib` PASS; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` clean / PASS.
  Full gate, e2e, launcher and docs site not run / not edited (brief: the docs-site edits are in the report).
