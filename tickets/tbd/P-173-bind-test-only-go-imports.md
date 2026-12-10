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
- [ ] A project whose `Main.kt` imports no `go.strings` while `MainTest.kt` does: `gokt bind` writes `build/gokt/bindings/go/strings.kt`; `./gradlew -PideProbe compileKotlin` reports no `e: file:` line
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Seen in P-169: the scaffolded app test imports `go.strings.toUpper`; once the app's `Main.kt` called a library instead, the probe reported `Unresolved reference 'go'` in `MainTest.kt`, while `goktTest` passed.
