# P-260 · The JVM binder and stub generator go: driver tests and goldens on the native `gokt`'s stubs

| Field | Value |
|---|---|
| Stage / WP | compiler runtime and memory: move into gokt (owner 2026-12-12), follow-up of P-252c / P-253 |
| Depends on | P-252c, P-253 |
| Route | major |
| Spec | docs/adr/0033-native-gokt-launcher.md, "Implemented: P-253" and "Implemented: P-252c" (last bullet) |

## Goal
One binder and one stub generator: the native `gokt`'s (`launcher/.../Binding.kt`, `StubGen.kt`); `GoBindings`, `BindingCache`, `BindRunner` and `stubgen` leave `compiler/driver` (Q634).

## Scope
- in: the compile of a request without `"stubs"`: today `CompileMain` binds itself (a native `gokt` of another version wrote the request, P-253 sends stubs only to a toolchain of its own version). Decide what happens instead (refuse with one line naming both versions, or the native `gokt` always sends stubs and the format says which stub generator version they need) and write it into ADR-0033.
- in: `tests/runner` `GoldenRunner` binds its loose cases with `GoBindings(...).stubsFor`: through the native `gokt bind --sources <dir> --work <dir>` (P-252c) or its hidden `bind-stubs`.
- in: the driver test suites that compile with Go stubs through `GoBindings` (`GoCallsTest`, `LineCoverageTest`, `CollectionChainFusionTest`, `StdlibExtCheckTest`, `BlankImportProblemsTest`, `GoNameResolutionTest`, `BindClosureKeysTest`, `BindingCacheTest`, the `stubgen` tests, `WarmCompileBench`): native stubs from a Gradle-built `gokt` (task `nativeGokt`), or moved to launcher tests where they test the binder itself.
- in: `cli/.../NativeBindingTest.kt` (the two binders held together) goes or becomes a fixture test of the native stubs; `Gokt.compile`'s own binding path and `Gokt.stubsFor` / `bindingsOf` / `testStubsAfterBuild` / `defaultBindDir` go.
- out: `SourceNames` stays (`SourceFacts` of `CompileMain`); `stubgen.Json` (the request reader) and `NameMapper.sanitize` (used by `Library`) move next to their users if `stubgen` goes.

## Acceptance criteria
- [x] grep-level: no `GoBindings`, `BindingCache`, `BindRunner` or `StubGenerator` left in `compiler/driver/src/main` and `cli/src/main`
- [ ] `check`, `e2eTest`, `interopTest`, `-p gradle-plugin check`, `launcherCheck` green; golden `.go` files unchanged
- [x] a request without stubs gets the behaviour the ADR amendment names (test)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found in P-252c: removing the JVM binder there would have moved about ten driver test suites and the golden runner as well, which is a change of its own.
- The binding cache keys are shared (ADR-0036, P-183), so the JVM and the native `gokt` already reuse each other's entries; nothing to migrate in users' caches.

## Completion note
- Date: 2026-12-12
- Summary:
  1. **Decision (ADR-0033 "Implemented: P-260"): a request without `"stubs"` is refused.** `CompileMain` (also through the warm worker) prints `gokt: the compile request <file> (gokt Y) names no Go binding stubs: this toolchain (gokotlin X) compiles with the stubs of the native gokt of its own version and binds nothing itself: use gokt X (go install …/gokt@X)` and exits 2, with no response and nothing compiled or bound. The native `gokt` refuses a toolchain of another version that reads requests in `projectBinder` (after the no-op decision, before a JVM starts; `otherVersionStubs`, exit 2); `compileStubs` and `ideStubsAfterCompile` lost their null paths. Option (b) (a stub format number) was rejected: a number not bumped by hand gives silently wrong Go. **Request format not bumped**: `"stubs"` stays optional in format 1 (`gokt build-request` leaves it out; a P-252a..c toolchain still binds itself).
  2. **Removed** from `compiler/driver`: `GoBindings`, `BindingCache`, `BindRunner`, `stubgen/` (BindModel, NameMapper, NonNullSymbols, PackageStub, StubGenerator, TypeMapper). From `cli`: `Gokt.stubsFor`, `COMPILE_STUBS`, `testsBindMore`, `bindingsOf`, `testStubsAfterBuild`, `defaultBindDir`, the binding path of `Gokt.compile` / `Export.compile` (both take the request's stubs), `ProjectLayout.bindNonNull` / `uncompiledTestFiles` / the `uncompiledTests` parameter, `BindSetup` in `CompileMain.main`. **Moved**: `stubgen.Json` -> `cli/.../Json.kt` (`gokotlin.cli.Json`, `JsonException`); `NameMapper.sanitize` -> `Dependencies.sanitize` (Library.kt). `SourceNames` stays.
  3. **Tests on the native stubs.** Driver test tasks and `goldenTest` depend on `nativeGokt` and get `GOKT_NATIVE`. `NativeStubs` (driver test helper) runs `gokt bind-stubs` for GoCallsTest, LineCoverageTest, CollectionChainFusionTest, StdlibExtCheckTest, WarmCompileBench; new hidden `gokt stub-gen --out <dir> [--non-null a,b] <bind.json>...` runs the generator alone for StubGeneratorTest (78 cases) and StubFrontendTest. `GoldenRunner` binds each case through `gokt bind-stubs` (`tests/runner/.../NativeBind.kt`, same `<work>/_bindings` layout, transitive unless `GOKT_BIND_TRANSITIVE=0`). Binder tests ported to the launcher: `launcher/src/test/kotlin/BinderTest.kt` (25 cases: source packages and extensions, `@GoBlankImport`, batched name resolution with its `go list` count, probe = `go list` alone, closure keys incl. the go.sum-less proxy case and a symlinked package, the binding cache with a fake `gokt-bind`, the other-version refusal); `BindingTest` gained the lowerCamel table, `referencedPackagesOf` and the schema-version refusal. `NativeBindingTest` -> `NativeSourceScanTest` (only the `SourceNames` vs launcher lexer half).
- Deviations: StubGeneratorTest / StubFrontendTest stay JVM tests driving the native generator through the new hidden `gokt stub-gen` instead of being rewritten in the dialect (78 cases of JSON fixtures in Kotlin raw strings); two of its 80 cases (lowerCamel table, referenced packages) moved to the launcher's `BindingTest`. Not ported (Q661): cases that injected a closure function or a schema constant, the P-87 second-pass log, and the JVM `BindRunner` lookup.
- Findings: Q660 (a project pinned to another request-reading toolchain needs that version's `gokt`), Q661 (unported binder test cases). Q634 moved to `docs/close_questions.md` (resolved; the source-name half accepted, held by NativeSourceScanTest).
- Grep-level check: `grep -rn "GoBindings\|BindingCache\|BindRunner\|StubGenerator" compiler/driver/src/main cli/src/main` -> no match.
- Verification:
  - `./gradlew :cli:installDist launcherSync` -> gokt/ regenerated (BindCommands, Binding, CompileRequest, Launcher, NativeBind, NativeBuild, NativeExport, StubGen); `./gradlew launcherCheck` -> `check-launcher: OK` (launcher unit tests incl. BinderTest 25/25, BindingTest)
  - `./gradlew :compiler:driver:test` -> 243 tests, 0 failed (1 skipped, pre-existing)
  - `./gradlew :cli:test` -> 143 tests, 0 failed
  - `./gradlew goldenTest` -> 485 passed, 0 failed, 0 skipped; no golden `.go` changed (`git status tests/`)
  - `./gradlew e2eTest` -> 24 passed; `./gradlew interopTest` -> 9 passed
  - not run here (sentinel gate): full `check`, `-p gradle-plugin check`
