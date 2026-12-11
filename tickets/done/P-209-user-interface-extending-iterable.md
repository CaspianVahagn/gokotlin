# P-209 · An interface of the user's code that extends `Iterable<Sq>` is no Go `rt.Iterable` (found in P-208)

| Field | Value |
|---|---|
| Stage / WP | compiler (interfaces, Q124 follow-up), found in P-208 |
| Depends on | P-208 |
| Route | major |
| Spec | Q124 (`Iterable<T>` is `rt.Iterable[T]`), `ClassCodegen.declareInterface`, ADR-0021 |

## Goal
A value of an interface of the program that extends `Iterable<T>` is an `rt.Iterable[T]` in Go, so it can be iterated and given where an `Iterable` is expected.

## Scope
- in: `interface Squares : Iterable<Sq>`; `val i: Iterable<Sq> = squares` is today `cannot use sq (variable of interface type Squares) as rt.Iterable[*Sq] value: Squares does not implement rt.Iterable[*Sq] (missing method Iterator)` (vet, verified 2026-12-11; the Go interface is `type Squares interface{}`); `for (s in squares)` is `unsupported: call of iterator: no Go method`.
- in: P-208 reports `squares` given as `Iterable<Shape>` (`an interface of the program that extends Iterable is no Go rt.Iterable yet (Q556)`); once the interface embeds `rt.Iterable[*Sq]`, drop that check in `IrToGo.userIterableConv` and let `rt.WidenIterable` take it.
- in: the same for `Iterator<T>` if an interface of the program extends it.
- out: stdlib `Iterable<Sq>` as `Iterable<Shape>` (P-210)

## Deliverables
- `compiler/backend` (`ClassCodegen` interface embeds); golden case (output)

## Acceptance criteria
- [ ] the forms above compile and print the Kotlin result; golden `user_iterable_widen_unsupported` loses its `Squares` line, `user_iterable_widening` gains it
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `compiler/backend/.../codegen/ClassCodegen.kt`: `declareInterface` embeds `rt.Iterable[T]` / `rt.Iterator[T]` for a supertype `Iterable<T>` / `Iterator<T>`
  (`type Squares interface { rt.Iterable[*Sq] }`; not when the interface declares the methods again, `override fun iterator()`), and the interface of an abstract / open
  class embeds it when the class leaves a library member to its subclasses (`abstract class Shapes : Iterable<Shape>` without `iterator()`, whose own `iterator().next()` is
  `s.self.Iterator().Next()`). `ClassCodegen.call`: a call of a fake override of `Iterable.iterator` / `Iterator.hasNext` / `next` that no class of the program implements on the
  way (`squares.iterator()`, the `for` loop) is the rt method (`StdlibMembers.inheritedIteratorName`), was `call of iterator: no Go method`. `IrToGo.userIterableConv` no
  longer reports an interface of the program (Q556): `rt.WidenIterable[Shape, *Sq](squares)`. The forms of the ticket compile and print Kotlin's result: `val i: Iterable<Sq> = squares`,
  `for (s in squares)`, `squares` as `Iterable<Shape>`; the same for an interface that extends `Iterator<Sq>` (`while (c.hasNext()) c.next()`).
- Golden changes: new `user_iterable_interfaces` (the ticket's forms, nullable / function result / generic function, a subinterface, an interface that declares `iterator()` again,
  one with a default `iterator()`, a generic one, a sealed one, an `Iterator` interface, an abstract class, type tests of the view; output checked against Kotlin's semantics by hand);
  `user_iterable_widen_unsupported` loses its `Squares` line (now `MaybeInts`, an interface of `Int?` elements as `Iterable<Any?>`, still reported by the element check);
  `user_iterable_widening` gains `Squares` (`fromSquares`, `total(squares)`; two `Total(rt.WidenIterable[Shape, *Sq](rt.Unview(v).(*Bag)))` are now `Total(v)`, see P-211).
- Deviations from ticket/spec (+ ADR link): none. Beyond the named forms, in the same family: the abstract class that leaves `iterator()` to its subclasses (its interface had no
  `Iterator` either).
- Findings / open questions added to docs/open-questions.md: Q556 resolved; Q560 (a class implementing `Iterator<Sq>` as `Iterator<Shape>` is a vet error, new ticket P-213).
- Verification (targeted only, owner rule; one run for P-209..P-211): `./gradlew goldenTest -Pcase=` each new case (`user_iterable_interfaces`, `stdlib_iterable_widening`, `template_var_switch_edges`) and each changed one (`user_iterable_widening` (.go/.kt/.out), `user_iterable_widen_unsupported`, `collection_widen_unsupported` (.kt/.err)): PASS; neighbours one by one, all PASS, no `.go` changed: `type_test_of_comparable_star`, `box_into_comparable_star`, `function_collection_adapters`, `iterable_values`, `collections_iter`, `iterators`, `iterators_unsupported`, `templates`, `intrinsic_template`, `when_basic`, `when_subjectless`, `expr_when`, `casts`, `casts_any_local`, `casts_cce`, `casts_unsupported`, `smart_casts_p13`, `pair_collection_components`, `pair_map_widen_unsupported`, `sequences_types`, `readable_val_if_when`, `sealed`, `nested_sealed`, `sealed_open`, `generics_sealed`, `data_object_sealed`, `mixed_map_literal`, `value_class_require`, `generic_map_lookup_elvis`, `collection_op_results`, `nullable_arrays`, `string_index_char`, `numeric_edges`, `pair_widen_nested_components`, `codegen_papercuts`, `go_iface_result`, `go_tuples`, `result`, `generics_open`, `reified_casts`, `inline_member_generic_reified_safe_cast`, `classes_basic`, `interfaces`, `interfaces_props`, `interfaces_unsupported`, `fun_interface_sam`, `fun_interface_sam_full`, `generics`, `generics_more`, `generics_list_widening`, `function_type_widening`, `list_function_widen_unsupported`, `list_function_box_widen_unsupported`, `star_projection`, `star_projection_unsupported`, `classes_unsupported`; `./gradlew :compiler:backend:test` PASS; `./gradlew :stdlib:checkStdlib` PASS. rt unchanged. Full gate, e2e, launcher and docs site not run / not edited (brief: the docs-site edits are in the report).
