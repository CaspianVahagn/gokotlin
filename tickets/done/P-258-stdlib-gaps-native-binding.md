# P-258 · Stdlib gaps hit by the native binding: `String.toULongOrNull()`, `arrayListOf`, `sortedWith` on a `Set` / `Iterable`, `List.single()`

| Field | Value |
|---|---|
| Stage / WP | stdlib (dogfooding findings of the native `gokt`) |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md (collections, strings); `stdlib/`; Q630 |

## Goal
The Kotlin stdlib calls that the launcher's port of the binder and the stub generator (P-253) could not use compile to Go with Kotlin's semantics: `String.toULongOrNull()` (and `toULong()`), `arrayListOf(...)`, `sortedWith(comparator)` on a `Set` and an `Iterable` (only `List.sortedWith` exists), and `List.single()` / `single { }`.

## Scope
- in: the functions, goldens, `docs/dialect.md`; the launcher's stand-ins replaced: `jvmULongOrNull` in `launcher/src/main/kotlin/StubGen.kt`, `mutableListOf` for `arrayListOf` in `SourceScan.kt`, `keys.toList().sortedWith` in `StubGen.kt` (`PackageStub.supertypes`), `Binding.kt` (`replacedContent`), `arguments[0]` for `single()` in `launcher/src/test/kotlin/BindingTest.kt`; `launcherSync`.
- out: the nullable-receiver and code generation problems found at the same time (P-259).

## Acceptance criteria
- [x] golden case with each function: `toULongOrNull` of `+7`, `18446744073709551615`, `18446744073709551616`, `-1`, `""`, `"1_0"`; `arrayListOf()` empty and with elements; `sortedWith` of a set and of a `map.keys`; `single()` of one element, of none and of two (the exceptions of Kotlin)
- [x] the launcher uses them; `launcherCheck` green
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Found while porting `GoBindings` and `stubgen` to the launcher (P-253): the frontend reported `Unresolved reference` for each. Kotlin's `toULongOrNull` also takes the decimal digits of other scripts (`Character.digit`); the stand-in takes ASCII digits only, which is all a Go constant from gokt-bind holds.

## Completion note
- Date: 2026-12-13
- Summary: `String.toULongOrNull()` / `toULong()` are `@GoIntrinsic`s of the new `strutil.ParseUint64OrNil` / `ParseUint64` (`*uint64` or nil; a leading `+` allowed but not alone, `-`, `_`, `0x`, spaces refused, `null` beyond 2^64 - 1; `toULong()` throws `NumberFormatException("Invalid number format: '...'")`, Kotlin's own message for the unsigned parse). `arrayListOf(vararg)` is the `mutableListOf` literal `&[]T{...}`. `Set<T>.sortedWith(cmp)` (also `m.keys`) and `Iterable<T>.sortedWith(cmp)` are inline: the elements collected into a new list (`toList()`), then `slices.SortStableFunc` as `List.sortedWith`, which keeps its own overload (the goldens that use it are unchanged). `List<T>.single()` / `single { }` are inline in `Aggregates.kt` with Kotlin's exceptions and messages (`List is empty.`, `List has more than one element.`, `Collection contains no element matching the predicate.`, `Collection contains more than one matching element.`; the predicate scan stops at the second match). Table-driven Go tests `TestParseUint64OrNil`, `TestParseUint64`. Golden `stdlib_binding_gaps` (`+7`, `18446744073709551615`, `18446744073709551616`, `-1`, `""`, `1_0`, `+`, `007`, `toULong` ok and failing; `arrayListOf()` empty and with elements, both added to; `sortedWith` of a set, an empty set, `m.keys`, `m.values`, a class implementing `Iterable`, an `Iterable` value, a `List`; `single()` of one, none, two; `single { }` one match, none, two with the count of predicate calls). Launcher: `jvmULongOrNull` removed (`StubGen.kt` calls `toULongOrNull()`, `BindingTest` tests it natively), `arrayListOf` in `SourceScan.kt` (as the JVM `SourceNames`), `keys.sortedWith` in `StubGen.kt` (`supertypes`) and `Binding.kt` (`replacedContent`; one copy less in the generated Go), `arguments.single()` in `BindingTest`; `launcherSync` regenerated `gokt/`. `docs/dialect.md`: Aggregates table + empty-collection note, `Iterable` receivers, sets bullet (the stale "Not there: sortedWith / compareBy" removed), String API table (`toULong`, `sortedWith` row), `arrayListOf` beside the `ArrayList` aliases. Q630 moved to `docs/close_questions.md`.
- Deviations from ticket/spec (+ ADR link): none. Not added (not asked): `toULongOrNull(radix)`, `single()` / `singleOrNull` on a `Set` / `Iterable` (an unresolved reference, as before). Kotlin's `toULongOrNull` takes the decimal digits of other scripts; this one ASCII only (documented).
- Findings / open questions added to docs/open-questions.md: none.
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=stdlib_binding_gaps` -> pass; existing goldens with `sortedWith` / `toULong`-adjacent unsigned code (`comparator_compare_by`, `nil_slice_copies`, `stdlib_collection_gaps`, `unsigned_basics`, `unsigned_more`, `collections_core`, `collections_map_set`, `set_of_lists`, `user_iterable_widening`, `mutable_list_iterable_view`, ...: 22 cases) -> pass unchanged; `mise exec -- ./gradlew :stdlib:checkStdlib` -> pass; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` -> pass; `mise exec -- ./gradlew launcherSync` -> regenerated; `mise exec -- ./gradlew launcherCheck` -> `check-launcher: OK`. Full gate left to the sentinel.
