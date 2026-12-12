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
- [ ] grep-level: no `GoBindings`, `BindingCache`, `BindRunner` or `StubGenerator` left in `compiler/driver/src/main` and `cli/src/main`
- [ ] `check`, `e2eTest`, `interopTest`, `-p gradle-plugin check`, `launcherCheck` green; golden `.go` files unchanged
- [ ] a request without stubs gets the behaviour the ADR amendment names (test)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found in P-252c: removing the JVM binder there would have moved about ten driver test suites and the golden runner as well, which is a change of its own.
- The binding cache keys are shared (ADR-0036, P-183), so the JVM and the native `gokt` already reuse each other's entries; nothing to migrate in users' caches.
