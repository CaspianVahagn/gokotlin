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
- [ ] golden case with each function: `toULongOrNull` of `+7`, `18446744073709551615`, `18446744073709551616`, `-1`, `""`, `"1_0"`; `arrayListOf()` empty and with elements; `sortedWith` of a set and of a `map.keys`; `single()` of one element, of none and of two (the exceptions of Kotlin)
- [ ] the launcher uses them; `launcherCheck` green
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found while porting `GoBindings` and `stubgen` to the launcher (P-253): the frontend reported `Unresolved reference` for each. Kotlin's `toULongOrNull` also takes the decimal digits of other scripts (`Character.digit`); the stand-in takes ASCII digits only, which is all a Go constant from gokt-bind holds.
