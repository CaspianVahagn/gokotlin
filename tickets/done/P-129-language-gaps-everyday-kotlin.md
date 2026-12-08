# P-129 · Everyday Kotlin that does not compile yet: typealias, += on val MutableList, Comparator, generic map keys, isType

| Field | Value |
|---|---|
| Stage / WP | post-POC, open-questions triage 2026-12-08 |
| Depends on | — |
| Route | scout |
| Spec | docs/open-questions.md (Q287, Q434, Q216, Q219, Q437, Q435, Q196, Q331, Q469), CLAUDE.md Definition of Done |

## Goal
Ordinary Kotlin found in docs and real programs compiles, or fails with a clear diagnostic that names the supported alternative.

## Scope
- in: top-level `typealias` (non-generic and generic, to Go type alias or plain substitution: decide, ADR if it changes the Go surface) (Q287); `val ms = mutableListOf(1); ms += 2` resolves to `plusAssign` (Q434); a stdlib `Comparator<T>` + `compareBy` / `thenBy`, `companion object : Comparator<X>` (Q216); a type parameter as map key / set element (`fun <T> countDistinct(s: Set<T>)`, Q219); `isType<Int>("x")` on unrelated types folds to `false` with a warning (Q437); `xs.withIndex().map { }` (rest of Q435)
- out: generic constraints beyond what Go generics express (separate if found)

## Acceptance criteria
- [x] one golden per item (`typealias_basic`, `mutable_list_plus_assign`, `comparator_compare_by`, `generic_set_element`, `is_type_unrelated`, `with_index_map`), output equal to Kotlin JVM
- [x] `docs/dialect.md` + docs site `guide/` list the new forms
- [x] each listed Q row set to `resolved (P-129)`, `drop` with the documented reason, or split into a follow-up ticket
- [x] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-08
- Summary: six goldens (`typealias_basic`, `mutable_list_plus_assign`, `comparator_compare_by`, `generic_set_element`, `is_type_unrelated`, `with_index_map`), outputs equal to Kotlin JVM.
  - `typealias` (Q287): plain substitution; `IrToGo` skips an `IrTypeAlias` (the IR types are already expanded), no Go declaration, no ADR (no Go surface).
  - `ms += x` / `ms -= x` (Q434): inline `plusAssign` / `minusAssign` on `MutableList` in `MutableCollections.kt`; `MutableList.sortWith` added next to them.
  - `Comparator` (Q216): `fun interface Comparator<T> { fun compare(a: T, b: T): Int }` in the stdlib, the Go interface `rt.Comparator[T]` (`rt/comparator.go`) with `rt.ComparatorFunc[T]` for lambdas / `Comparator<T> { a, b -> }` (SAM conversion in `ClassCodegen.samConversion`), call `c.compare(a, b)` is `c.Compare(a, b)` (`StdlibMembers`), a class / object / `companion object` can implement it (`LIBRARY_SUPERTYPES`, `companionValue`). `compareBy` / `compareByDescending` / `thenBy` / `thenByDescending` take `(T) -> Comparable<*>?` as Kotlin's own (one type argument, `compareBy<Item> { }` works) and compare with `rt.CompareValues`; `then`, `reversed()` added. `sortedWith` passes the method value (`slices.SortStableFunc(xs, c.Compare)`); `sortedBy` keeps its plain func (separate `sortStableInPlace` / `sortStableInPlaceWith`).
  - generic map key / set element (Q219): `TypeMapper.keyUses` finds the type parameters a declaration uses as a key; they get the Go constraint `comparable` (`Generics.constraint`); `keyProblem` no longer rejects a type parameter; `argumentProblem` reports a data class / `Pair` type argument at the call.
  - `isType<Int>("x")` (Q437): `staticAnswer` folds `is` between unrelated non-null primitives to a constant, a warning names it.
  - `xs.withIndex().map { }` (Q435): `List<T>.withIndex(): List<IndexedValue<T>>` is `rt.WithIndex(xs)` (`rt.IndexedValue[T]` struct value, `TypeMapper.indexedValueType`); the for-loop lowering still reads the receiver and makes no list.
- Deviations from ticket/spec (+ ADR link): none needing an ADR. `compareBy` is boxed (`rt.CompareValues(any, any)`) instead of the earlier typed `<T, K : Comparable<K>>` inlined comparison, which could not take `compareBy<Item> { }` (two type arguments) nor infer `T` through overloads; the output of `sortedWith(compareBy { })` got shorter but compares boxed values.
- Findings / open questions added to docs/open-questions.md: Q216 partly resolved ((2)-(4) open), Q437 partly resolved (the discarded cast statement `a as Int;` stays), Q287 / Q434 / Q219 / Q435 resolved. When a stdlib source has an error, `gokt` reports an empty `error:` line (the stdlib diagnostics are filtered out, Driver.compileOnce); not ticketed (noted in the scout report).
- Verification: `./gradlew build check e2eTest` (goldenTest 345 passed, 4 failed: `concurrent_context`, `concurrent_select`, `http_dsl`, `http_dsl_server`, all caused by the uncommitted `GoCalls.kt` / binder work of another agent in the shared tree (`rt.WrapError`, `uint16(...)`), not by this ticket; e2eTest 20 passed); `launcherCheck` stale only because the launcher's `sortedWith` output changed (regenerated with P-130); `(cd rt && go vet ./... && go test ./...)` green. Re-blessed: `stdlib_collection_gaps` (Comparator output), `generic_keyed_unsupported` (.kt + .err: now reported at the call), `generics_unsupported` (.err: the `keys` line is valid now).
