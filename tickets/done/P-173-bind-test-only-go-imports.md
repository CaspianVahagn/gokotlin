# P-173 · `gokt bind` / `goktStubs` also bind the `go.*` imports of the tests

| Field | Value |
|---|---|
| Stage / WP | tooling (CLI, Gradle plugin), found in P-169 (Q512) |
| Depends on | — |
| Route | major |
| Spec | `docs/dialect.md` `gokt bind`; `docs/ide.md` `goktStubs`; P-45 (tests in the analysis) |

## Goal
A Go package imported only by `src/test/kotlin` has stubs in `build/gokt/bindings`, so the IDE analysis (which includes the tests, P-45) resolves it.

## Scope
- in: `gokt bind` (`Main.kt` `stubs`, `ProjectLayout.load(tests = false)`) binds the imports of the test sources too; the inputs of `goktStubs` include the test sources; the stubs of the build itself are unchanged (`gokt build` does not compile the tests).
- out: binding cache layout.

## Deliverables
- `cli/src/main/kotlin/gokotlin/cli/Main.kt` – stubs with test sources
- `gradle-plugin/src/main/kotlin/gokotlin/gradle/GokotlinPlugin.kt` – `goktStubs` inputs
- a CLI test and a TestKit probe case

## Acceptance criteria
- [x] A project whose `Main.kt` imports no `go.strings` while `MainTest.kt` does: `gokt bind` writes `build/gokt/bindings/go/strings.kt`; `./gradlew -PideProbe compileKotlin` reports no `e: file:` line
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Seen in P-169: the scaffolded app test imports `go.strings.toUpper`; once the app's `Main.kt` called a library instead, the probe reported `Unresolved reference 'go'` in `MainTest.kt`, while `goktTest` passed.

## Completion note
- Date: 2026-12-10 (recovered and finished 2026-12-11 after the crash of 2026-12-10)
- Summary: `gokt bind` / `gokt stubs` (`Gokt.stubs`, `cli/.../Main.kt`) binds the `go.*` imports of the files of the test directory (`test` of `gokt.yaml`, `ProjectLayout.uncompiledTestFiles`) with the sources'; when only the tests' packages cannot be bound it writes the stubs of the sources and prints `gokt: warning: the stubs cover the sources only, ...` (exit 0; a problem of the sources still fails). `gokt build` (and `gokt export`) still compile with the stubs of the sources alone, so a test-only package is never needed by the main build and cannot change its Go; after the compile they write the stubs of sources and tests to `build/gokt/bindings` again (`Gokt.testStubsAfterBuild`, best effort, silent unless `GOKT_VERBOSE=1`, nothing written when the tests need no other package), because the main build writes the same directory and its stale-stub removal would otherwise take the tests' stubs away from the IDE after every build. `GoBindings.request` / `Request` (the package set of some sources, composable with `+`) and a memo of the `go.*` name resolution (`go list` once per name). Gradle: the test sources are inputs of `goktStubs` (`GoktStubsTask.testSources`); `goktBuild` then leaves the same stubs, so `goktStubs` stays up to date after it.
- Tests: `CliTest` "stubs bind the go imports of the tests too and a build without tests leaves them (P-173)" (Main.kt without Go imports, MainTest.kt with `go.strings.toUpper`: `gokt bind` writes `go/strings.kt`, a build keeps it and writes it again when it was deleted, `gokt test` compiles) and "a Go package of the tests that cannot be bound fails neither the build nor the stubs of the sources (P-173)" (a test imports a local module with a type error: build exit 0, `gokt bind` writes `go/strings.kt` and warns, `gokt test` exits 1 naming the error); TestKit `GokotlinPluginTest` "goktStubs binds the go imports of the tests, goktBuild keeps them and the IDE model resolves a test-only Go package (P-173)" (`goktStubs`, `-PideProbe compileKotlin` with no `e: file:` line, `goktBuild goktStubs` keeps the stubs and `goktStubs` is UP-TO-DATE, a changed test import reruns `goktStubs`, `goktTest`); the P-169 workspace test no longer imports `go.strings` in app-a's `Main.kt` (the workaround), its probe still has no `e: file:` line.
- Deviations from ticket/spec (+ ADR link): beyond the scope list, `gokt build` / `gokt export` rewrite the IDE stubs with the tests' packages after their compile (see Summary: without it every build undid `gokt bind`). The compile of the build is unchanged. No ADR (no dialect rule; `docs/dialect.md` and `docs/ide.md` updated).
- Q523 not addressed here (a go.mod policy, not the binding): its test-only variant is Q527; the launcher's `gokt doctor` stubs check ignores test imports: Q528.
- Findings / open questions added to docs/open-questions.md: Q527, Q528
- Recovery (2026-12-11): applied from the saved patch onto master after P-179 (both touch `Gokt.build`: the tests' stubs are written right after the compile, P-179's go.mod completion after a successful one; independent). Reviewed against the criteria; the code was complete, the open items were the gate and the docs site: `interop/bindings`, `start/ide`, `reference/agents.md` (the "stubs for test-only imports are not there yet" remark removed). Open questions numbered Q527, Q528.
- Verification (2026-12-11, targeted per owner instruction; the sentinel runs the full gate): `./gradlew :cli:test --tests gokotlin.cli.CliTest --tests gokotlin.cli.ExportTest --tests gokotlin.cli.DependenciesTest` 40 + 8 + 32 PASS; `./gradlew :compiler:driver:test --tests '*BindingCacheTest*'` 10 PASS; `./gradlew :cli:installDist` then `./gradlew -p gradle-plugin test` with the P-173, P-169 (workspace, workaround removed), P-145 and P-175 cases 4/4 PASS.
