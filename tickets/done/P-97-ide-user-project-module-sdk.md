# P-97 · IntelliJ plugin: clear the module SDK of user projects too (Q224)

| Field | Value |
|---|---|
| Stage / WP | post-POC (IDE) |
| Depends on | S8-13 |
| Route | drone |
| Spec | docs/adr/0014-ide-modules-without-jdk.md, docs/ide.md (Q224), docs/open-questions.md Q224 |

## Goal
A project that applies the gokotlin Gradle plugin shows no false red after a Gradle sync: its source-set modules are analysed without a JDK, as the repository's `ide-*` modules are.

## Scope
- in: `intellij-plugin/.../GoktModuleSdk.kt`: `isAnalysisModule` also matches the modules of a gokotlin user project. Candidate signal: the module's Gradle project dir has `gokt.yaml` or `go.mod` and the module depends on the extracted stdlib `build/gokt/stdlib` (more robust than names: `<root>.main`, `<root>.test`).
- in: remove the Q224 workaround from docs/ide.md, close Q224.
- out: anything in the Gradle plugin (`-no-jdk` is already passed, the IDE ignores it).

## Found
v0.2.0-alpha.5 playground (`gokt_playground/playground`, module `playground.main`, SDK `temurin-25 (mise)`): `q.ageGroups.isEmpty()` "Unresolved reference 'isEmpty'", `for ((i, v) in list.withIndex())` "Destructuring of type 'Char' requires operator function 'component1()'", `x !in list` "Unresolved reference 'contains'". `gokt build` / `goktRun` are fine; `isNotEmpty()` (a gokotlin extension, no JDK member) resolves. Q224 was planned for S8-11, which closed as a debugger ticket without it.

## Acceptance criteria
- [x] `GoktModuleSdkTest`: a `<root>.main` / `<root>.test` module of a project with `gokt.yaml` is an analysis module; an unrelated JVM module of the same name pattern without `gokt.yaml` is not
- [x] manual: `gokt init` scaffold opened in IntelliJ, Gradle sync, `List.isEmpty()` / `withIndex()` / `!in` show no red, Module SDK of `<root>.main` is `<No SDK>` after a second sync
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-05
- Summary: `GoktModuleSdk.analysisModules` also takes modules for which `isGoktProjectModule` holds: the Gradle project path (`ExternalSystemApiUtil.getExternalProjectPath`) or a content root, or up to three directories above it, is a gokotlin project directory (`gokt.yaml`, or `go.mod` + `src/main/kotlin`). Name-independent, so `<root>.main` / `.test` and a root module are covered; the repository's JVM modules have neither marker.
- Deviations: none. The go.mod fallback is for projects scaffolded before `gokt.yaml`.
- Findings: Q224 resolved (docs/open-questions.md); docs/ide.md workaround replaced.
- Verification: `./gradlew -p intellij-plugin test` 80 tests, 0 failures (3 new in `GoktModuleSdkTest`: gokt.yaml project, go.mod + Kotlin sources, JVM / Go-only modules keep the SDK); `buildPlugin` -> `build/distributions/gokotlin-intellij-plugin-0.2.0-alpha.5.zip`.
- Manual check: confirmed by the owner in IntelliJ on the playground project (`playground.main`): no false red after sync.
