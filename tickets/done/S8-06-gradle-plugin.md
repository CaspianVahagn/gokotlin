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
- [x] a sample project outside the repo tree (TestKit temp dir) with `includeBuild` of the plugin: `goktRun` prints the expected output
- [x] the sample's IDE model (TestKit: the Kotlin compile probe, as in S8-03) resolves `go.*` imports and the gokotlin stdlib with zero errors
- [x] `./gradlew check e2eTest` unchanged and green
- [ ] manual IntelliJ check of the sample per docs/ide.md (recorded in the completion note) **(pending user verification)**
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Keep the plugin free of Kotlin compiler internals: it only configures the Kotlin Gradle plugin and runs the gokt driver in a worker / separate JVM.
- The Kotlin Gradle plugin version applied by the user must match the pinned compiler (2.4.21): fail with a clear message otherwise.

## Completion note
- Date: 2026-12-03
- Summary: `gradle-plugin/` is a standalone build (plugin ID `io.github.caspianvahagn.gokotlin`, ADR-0026) that this repository includes with `pluginManagement { includeBuild("gradle-plugin") }`. It applies the Kotlin Gradle plugin at the pinned 2.4.21 (refuses another version with a message), sets the ADR-0010 analysis model (compiler arguments of `Session.kt`, no `kotlin-stdlib`, source roots `src/main/kotlin` + generated `go.*` stubs + the gokotlin stdlib sources extracted from the toolchain jar, JVM compile tasks disabled unless `-PideProbe`) and registers `goktStubs`, `goktBuild`, `goktRun` (`--args`), `goktDebug` (`--break`, `--listen`), `goktBind`, `goktStdlib`. The toolchain is the configuration `goktToolchain` (default `com.github.CaspianVahagn.gokotlin:cli:<plugin version>`, or an installed distribution with `gokotlin { goktHome }` / `-Pgokt.home`); `gokt-bind` is `go build` of a `bind/` checkout or `go install .../bind@<version>`, handed to `gokt` as `GOKT_BIND` (`GoBindings` / `Gokt.defaultBindDir` accept it; the only compiler-side change). Go and Delve are looked up on PATH with an install hint; Gradle must run on JDK 25 (message otherwise). The repository's `:ide-*` and `:stdlib` modules now apply the plugin (root `build.gradle.kts` IDE section shrank to pointing it at `cli/build/install/gokt`, `bind/`, `stdlib/src`; golden/debug shared stubs and the root `goktRun -Pproject` stay). TestKit tests `gradle-plugin/src/test/.../GokotlinPluginTest.kt` on the fixture `tests/plugin/sample/`. `docs/ide.md` has the user-project setup and the manual steps; `gokt.version` (root `gradle.properties`) is the release version of the lockstep.
- Deviations from ticket/spec (+ ADR link): `goktTest` placeholder not added (no S8.3 exists). `goktStubs` before IDE sync is not feasible without a third-party sync trigger (Q223, as the ticket allowed). The plugin applies the Kotlin plugin itself instead of only configuring a user-applied one (ADR-0026). The repository's ide modules set `runTasks = false` (a root `goktRun` would run every module). The plugin build is not part of the root `check` (like `intellij-plugin/`): `./gradlew -p gradle-plugin check`.
- Findings / open questions added to docs/open-questions.md: Q223 (no sync trigger), Q224 (IntelliJ plugin clears the module SDK only of `ide-*` modules: a user project needs the manual `<No SDK>`), Q225 (JDK 25 for Gradle), Q226 (bind binary per project), Q227 (stdlib copy under build/gokt/stdlib), Q228 (root goktRun in multi-project builds).
- Verification: `./gradlew check :stdlib:checkStdlib :cli:test e2eTest` green (230 golden + debug, 5 e2e, CliTest 11, InitTest 5, DebugTest 2; the IDE modules do no work in `check`); `./gradlew -p gradle-plugin check` green (5 TestKit/unit tests: `goktRun` output, probe 0 errors and 1 error at its line when a type error is appended, compile tasks disabled and no JVM stdlib, missing Go message, Kotlin version message); probes of `:stdlib`, `:ide-e2e-io_writer`, `:ide-e2e-gin_sqlite`, `:ide-cli-hello`, `:ide-golden-args`, `:ide-golden-go_iface_writer`: 0 `e: file:` lines; `./gradlew ideStubs` green.
- Acceptance: criteria 1 (TestKit `goktRun prints the program output`), 2 (TestKit probe), 3 (gate above), 5 (Definition of Done: `docs/ide.md`, no generated Go changed) met. **Criterion 4 (manual IntelliJ check of the sample) is pending user verification:** exact steps in `docs/ide.md`, "Manual verification of the sample in IntelliJ (pending user verification, S8-06)"; record the result here and in Q224.
