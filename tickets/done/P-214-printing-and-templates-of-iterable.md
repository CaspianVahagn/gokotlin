# P-214 · Printing a null `Iterable?`, `"$shapes"` of an `Iterable`, `Iterable<T>.sumOf` (found in the P-206..P-211 docs pass)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave (found while verifying docs for P-208..P-211) |
| Depends on | P-208, P-211 |
| Route | major |
| Spec | docs/dialect.md (string templates, collections) |

## Goal
Three everyday forms on an `Iterable` give Kotlin's result.

## Scope
- in:
  1. `println(x)` of a null `Iterable<...>?` prints `<nil>` instead of `null` (`fun none(): Iterable<Int>? = null; println(none())`; also a null `rt.WidenIterable` view). A null `List<Int>?` prints `null` already.
  2. `"$shapes"` with `shapes: Iterable<Shape>` is `unsupported: value of type kotlin.collections.Iterable in a string template`; `println(shapes)` and a template of an `Any` holding it work. Make the template print as `println` does.
  3. `Iterable<T>.sumOf { }` is unresolved on an `Iterable` receiver (`Unresolved reference 'sumOf' on receiver of type 'Iterable<Shape>'`). Check which other everyday `Iterable` extensions (`sumOf`, `count`, `any`, `all`, `map`, `filter`, `first`, `toList`, `joinToString`) are missing on `Iterable` (as opposed to `List`) and add them in the stdlib (inline Kotlin first).
- out: P-212, P-213.

## Acceptance criteria
- [x] Goldens for the three forms (output checked by hand against Kotlin).
- [x] `:stdlib:checkStdlib` green; launcher impact stated (run `launcherSync` if its Go changes).
- [x] Definition of Done (CLAUDE.md).

## Completion note
- Date: 2026-12-11
- Summary: `compiler/backend/.../IrToGo.kt`: `argFor` (the `Any?` argument of `println` / `print`) and `templateParts` print an `Iterable`, nullable or not
  (`TypeMapper.isIterable`), with `rt.ToString`: a list in `rt.SliceIterable` prints `[a, b]`, a class of the program its `toString()`, a `rt.WidenIterable` view the
  `toString()` of its source, nil `null`. Before: `println` of a null `Iterable?` was `fmt.Println(nil interface)` (`<nil>`), `println(xs)` of a non-null one was
  `unsupported: kotlin.collections.Iterable passed as Any?` and `"$xs"` `unsupported: value of type kotlin.collections.Iterable in a string template`. `rt` unchanged.
  New `stdlib/src/kotlin/collections/Iterables.kt`: inline `Iterable<T>` overloads of `sumOf` (`Int` / `Long` / `Double`, `@OverloadResolutionByLambdaReturnType`),
  `count()`, `count { }`, `any()`, `any { }`, `none()`, `none { }`, `all { }`, `first()`, `first { }`, `forEach { }`, `map { }`, `filter { }`, `toList()` and
  `joinToString` (both forms). None of them existed for an `Iterable` (only `List`, `Set`, `Sequence`, `IntProgression` receivers). Each is a `for` loop over the
  receiver, so the ForLoopsLowering picks the Go form (iterator calls for an `rt.Iterable` or a class, `range` for a `Collection` variable, a `for` clause for a range at
  the call); early exits are `found = true; break` as in the `List` overloads, `first` returns from the loop as `List.first { }` does. A `List` / `Set` / `IntProgression`
  receiver keeps its own overload (more specific); the new calls are not fused (`CollectionChainFusion` has no `Iterable` receiver). Beyond `Iterable` values they serve
  `Map.values` (`Collection`, was unresolved for these names) and ranges at the call (`(1..4).sumOf { }`, `('a'..'d').joinToString("")`).
- Golden changes: new `iterable_print_templates` (`println` / `print` of a null and a non-null `Iterable?` from a function, a null and a non-null widened view, a nil class
  pointer as `Iterable<Sq>?`, a class with `toString()`; templates of an `Iterable`, of null / list / empty results, `"concat " + xs`, a view over a class that sees a later
  `add`, a template inside a function of an `Iterable<Shape>?` parameter (null, class, view), an `Any?` holding a null `Iterable`, a nullable `var` set to null);
  new `iterable_everyday_calls` (every new overload on an `Iterable` value; the three `sumOf` overloads; a class that counts the elements it hands out, showing where
  `any` / `first` / `all` / `none` / `any()` stop; a non-local `return` from `forEach`; a generic `Iterable<T>` function; a widened view; empty receivers with both
  `NoSuchElementException` messages; `Iterable<Int?>`, `Iterable<Double>`, a `CharRange`; a nullable receiver through `?.`; `Map.values` with order-free results; ranges;
  `List` / `Set` keeping their overloads). Output of both checked against Kotlin's semantics by hand. No existing golden changed.
- Deviations from ticket/spec (+ ADR link): none. Beyond the named forms: `print(xs)` (same `argFor`), `none` and `forEach` (siblings of `any` / `all` used every day),
  and the receivers `Map.values` / ranges that the same overloads now serve. Limits (docs/dialect.md): `first()` on an empty `Iterable` that is a list at run time says
  `Collection is empty.` (Kotlin: `List is empty.`); the other aggregates / transforms (`fold`, `firstOrNull`, `find`, `min`, `sorted`, ...) still have no `Iterable`
  receiver; a range kept in a variable (P-123) and `withIndex()` of an `Iterable` / array as a receiver stay diagnostics.
- Findings / open questions added to docs/open-questions.md: Q561 (a `MutableList` given as an `Iterable` is `rt.SliceIterable[T](*ml)` and misses a later `add`;
  new ticket P-215).
- Launcher: `launcher/src` has no `Iterable` value and no call these overloads could newly resolve (they only resolve calls that were errors before), so its generated Go
  is unchanged; `launcherSync` not run.
- Verification (targeted only, owner rule): `./gradlew goldenTest -Pcase=iterable_print_templates` PASS, `-Pcase=iterable_everyday_calls` PASS; neighbours one by one,
  all PASS, no `.go` changed: `templates`, `intrinsic_template`, `template_var_switch_edges`, `iterable_values`, `collections_iter`, `iterators`, `user_iterable_widening`,
  `stdlib_iterable_widening`, `print_mutable_collections`, `everyday_calls`, `collection_transforms`, `collection_fusion`, `go_named_map_slice`, `hashed_collections_usage`,
  `inline_constant_conditions`, `list_copy_slices_clone`, `list_factory_and_range_map`, `map_iteration_api`, `sequences_basic`, `user_iterable_interfaces`, `with_index_map`,
  `user_iterable_widen_unsupported`, `collection_widen_unsupported`, `iterators_unsupported`, `function_collection_adapters`, `array_slice_ops`,
  `concurrent_coroutine_interop`, `enum_entry_bodies`, `export_types`, `flow`, `generics_more`, `go_tags`, `go_tags_multi`, `inline_member_generic_reified_safe_cast`,
  `sequences_lazy`, `collection_aggregates`, `collection_search`, `collection_chain`, `collection_fusion_inline`, `collection_fusion_gate`; `./gradlew :stdlib:checkStdlib`
  PASS; `./gradlew :compiler:backend:test` PASS. rt unchanged. Full gate, e2e, launcher and docs site not run / not edited (brief: the docs-site edits are in the report).
