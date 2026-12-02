# S8-06 · Gradle plugin `gokotlin` (local use via includeBuild)

| Field | Value |
|---|---|
| Stage / WP | S8.1 / S8.4 (plan), v0.2 tooling |
| Depends on | S8-05, S8-02, S8-03 |
| Route | scout |
| Spec | docs/adr/0010-ide-analysis-model.md; docs/ide.md; docs/spec/07-test-harness-and-cli.md#gokt-build--gokt-run-s8-01-lite |

## Goal
A gokotlin project outside this repo gets IDE analysis and build/run tasks by applying one plugin: `plugins { id("<plugin id>") }`.

## Scope
- in: plugin module `gradle-plugin/` (new included build), plugin ID from S8-05
- in: the ADR-0010 analysis model as plugin code: the project's Kotlin source set analysed with gokotlin's stdlib sources as the only stdlib and the generated
  Go stubs as a generated source root (`-Xstdlib-compilation -Xallow-kotlin-package -Xdont-warn-on-error-suppression -no-stdlib -no-reflect -no-jdk`),
  JVM compile tasks disabled
- in: tasks `goktStubs`, `goktBuild`, `goktRun` (args passthrough), `goktTest` placeholder only if S8.3 exists; `goktStubs` runs before IDE sync
  if feasible (Q173)
- in: resolution of the toolchain: compiler/driver jar + stdlib sources by version (a Gradle configuration; locally from this repo's build),
  `gokt-bind` binary (built with `go build` from the pinned module version, cached), Go and Delve looked up on PATH with a clear error
- in: the repo's own `:ide-*` modules (S8-03) migrate to the plugin where that removes duplication
- in: Gradle TestKit functional tests on a sample project (sync model, `goktRun` output)
- out: publishing (S8-10); `gokt init` (S8-07); IntelliJ plugin (S8-09)

## Deliverables
- `gradle-plugin/` (new), `settings.gradle.kts` (`includeBuild`)
- `tests/plugin/sample/` (new) – TestKit fixture
- `docs/ide.md` – user-project setup with the plugin

## Acceptance criteria
- [ ] a sample project outside the repo tree (TestKit temp dir) with `includeBuild` of the plugin: `goktRun` prints the expected output
- [ ] the sample's IDE model (TestKit: the Kotlin compile probe, as in S8-03) resolves `go.*` imports and the gokotlin stdlib with zero errors
- [ ] `./gradlew check e2eTest` unchanged and green
- [ ] manual IntelliJ check of the sample per docs/ide.md (recorded in the completion note)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Keep the plugin free of Kotlin compiler internals: it only configures the Kotlin Gradle plugin and runs the gokt driver in a worker / separate JVM.
- The Kotlin Gradle plugin version applied by the user must match the pinned compiler (2.4.21): fail with a clear message otherwise.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
