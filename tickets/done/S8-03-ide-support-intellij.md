# S8-03 · IDE support: IntelliJ analyses gokotlin sources (highlighting, completion, Go imports, run)

| Field | Value |
|---|---|
| Stage / WP | S8.4 (plan), pulled forward |
| Depends on | S8-01, S5-04 |
| Route | research, then scout |
| Spec | gokotlin-implementation-plan.md §S8 (S8.4); docs/spec/07-test-harness-and-cli.md#gokt-build--gokt-run-s8-01-lite; docs/adr/0001-frontend-configuration.md; docs/adr/0009-go-binding-stubs.md |

## Goal
A gokotlin `.kt` file opened in IntelliJ (e.g. `tests/e2e/io_writer/src/main/kotlin/Main.kt`) gets highlighting, resolved imports (`go.fmt.fprintf`,
`go.io.Writer`), completion, type and parameter hints against the gokotlin stdlib and the Go binding stubs, and can be run from the IDE.

## Problem (observed 2026-12-02)
- The dialect sources (`stdlib/src/**`, `tests/golden/*.kt`, `tests/debug/*.kt`, `tests/e2e/*/src/main/kotlin`, `tests/cli/*/src/main/kotlin`) are in
  no Gradle source set, so IntelliJ treats them as loose files: no resolution, no hints.
- The gokotlin stdlib declares `package kotlin` (stdlib-compilation mode, ADR-0001). Inside a normal Kotlin/JVM module it would clash with the
  JVM stdlib (`kotlin.String`, `List`, `lazy`, `require`, ...).
- `import go.<pkg>.*` refers to stubs that only exist after `gokt build` / the golden runner (`build/gokt/bindings/go/**.kt`); the IDE does not
  know that directory.
- There is no IDE run entry; `gokt run` and `goldenTest -Pcase=` are terminal-only.

## Scope
- in (spike first, ADR): can the bundled IntelliJ Kotlin plugin (K2 mode) analyse a module whose *only* stdlib is `stdlib/src`? Candidate setup:
  an IDE-only Gradle module/source set per dialect root with `kotlin.stdlib.default.dependency=false`, free compiler args mirroring the
  frontend-bridge configuration (`-Xstdlib-compilation`, `-Xallow-kotlin-package`, no JDK classpath, the same `-X` flags as ADR-0001), source
  roots = the dialect sources + `stdlib/src` (or a dependency on an `:ide:stdlib` module holding it) + the generated bindings directory; its
  compile tasks disabled (analysis only, never part of `build`). Record the result and the chosen setup in an ADR.
- in: a command that writes the binding stubs for a project without compiling (`gokt stubs`, or a Gradle task `ideStubs` for the repo's
  test roots) so the IDE sees `go.*` packages after a Gradle sync; the stubs directory registered as a generated source root.
- in: running from the IDE: shared run configurations in `.run/` (committed): `gokt run` for the current e2e/cli project, `goldenTest` with
  `-Pcase=<name>`, `e2eTest`; documented how to add one for a user project.
- in: `docs/ide.md` (new): the IntelliJ setup checklist (Gradle JVM = Temurin 25, open via Gradle import, do not accept "Configure Kotlin",
  what highlights and what does not), plus the Kotlin LSP setup the plan names (S8.4) if it works with the same model.
- out: a custom IntelliJ plugin (gutter run icons for `fun main`, gokotlin diagnostics in the editor such as "unsupported construct",
  automatic stub regeneration on `go.mod` change): only if the spike shows the Gradle-model route cannot give resolution; then a separate
  ticket. Debugger integration (S8.5). VS Code.

## Deliverables
- `docs/adr/NNNN-ide-analysis-model.md` (new) – spike result: what the IDE resolves with the Gradle-model setup, what needs a plugin
- `ide/` Gradle module(s) or source-set wiring in `build.gradle.kts` / `settings.gradle.kts` (new) – analysis-only, excluded from `build`/`check`
- `cli/.../Main.kt` – `gokt stubs` (or the `ideStubs` task)
- `.run/*.run.xml` (new) – shared run configurations
- `docs/ide.md` (new); `README`/CLAUDE.md pointer

## Acceptance criteria
- [ ] After a Gradle sync, `tests/e2e/io_writer/src/main/kotlin/Main.kt` shows no unresolved references: `go.fmt.fprintf`, `go.io.Writer`,
      `go.strings.Builder` resolve to the stubs; `List<Byte>.toByteArray()`, `uppercase()`, `println` resolve to `stdlib/src`, not to the JVM stdlib
- [ ] Go-to-declaration on `fprintf` opens the generated stub with its KDoc; on `println` opens `stdlib/src/kotlin/...`
- [ ] A golden source (`tests/golden/go_iface_writer.kt`) and a stdlib file (`stdlib/src/kotlin/Lazy.kt`) highlight without red code
- [ ] A deliberate type error in an e2e source is shown in the editor
- [ ] `io_writer` runs from a shared run configuration and prints its expected output; `goldenTest` for one case runs from the IDE
- [ ] `./gradlew check :stdlib:checkStdlib e2eTest` unchanged and green; the IDE module adds no work to `build`/`check`
- [ ] `docs/ide.md` checklist followed on a fresh clone works (manual, recorded in the completion note)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Do not let IntelliJ's "Configure Kotlin in project" action edit the root build: it adds `kotlin("jvm") version ...` next to the catalog alias
  (duplicate plugin request) and `jvmToolchain(8)`; document this in docs/ide.md.
- `@GoIntrinsic` / bodyless `external` declarations in the stdlib must not show as errors in the IDE (the frontend-bridge suppresses
  `NON_MEMBER_FUNCTION_NO_BODY` etc. per file with `@file:Suppress`; check the IDE honours the same).
- Precedent for the compiler configuration: `compiler/frontend-bridge` (FrontendBridge.kt, Session.kt) and ADR-0001; stub output: S5-04
  (`compiler/driver/.../stubgen`), `GoBindings.kt` for the per-project binding run.
- If K2 IDE mode rejects `-Xstdlib-compilation`, fallback to evaluate before a plugin: a generated "IDE stdlib" jar of the gokotlin
  declarations under their real package names (no bodies) used as the module's stdlib.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-02
- Summary: IDE analysis modules `:ide-e2e-*`, `:ide-cli-*`, `:ide-golden`, `:ide-debug` plus `:stdlib` (root `build.gradle.kts` section "IDE analysis modules", `settings.gradle.kts`): source roots = project sources + generated stubs + `stdlib/src`, compiler args mirroring the bridge (`-Xstdlib-compilation -Xallow-kotlin-package -Xdont-warn-on-error-suppression -no-stdlib -no-jdk`), compile/jar/process/test tasks disabled (SKIPPED in `build`/`check`) unless `-PideProbe`. `gokt stubs` (project, and `--sources <dir> --work <dir>`), `./gradlew ideStubs`, `./gradlew goktRun`, shared `.run/*.run.xml`, `docs/ide.md`, ADR-0010. Stub files got an `@file:Suppress` (WRONG_MODIFIER_TARGET, ABSTRACT_MEMBER_NOT_IMPLEMENTED, REDECLARATION, ...) so a JVM-platform analysis does not flag `external`; `stdlib/src/kotlin/ranges/Ranges.kt` suppresses `VIRTUAL_MEMBER_HIDDEN`.
- Evidence: the Kotlin Gradle plugin probe (same K2 frontend and arguments the IDE imports) reports 0 frontend errors for `:stdlib` and every e2e/cli project (`io_writer` Main.kt resolves `fprintf`, `Writer`, `Builder`, `toByteArray`, `uppercase`, `println`), and reports a deliberate type error in `io_writer/Main.kt` and the one in `tests/cli/broken`.
- Deviations from ticket/spec (+ ADR link): criteria that need the IDE GUI (go-to-declaration, editor shows the type error, IDE run, fresh-clone checklist) are pending user verification, steps in `docs/ide.md` (ADR-0010, Q171). The golden-source criterion (`go_iface_writer.kt` without red code) is NOT met: cases clash in the default package, follow-up S8-04 (Q172). No `:ide:stdlib` module; a shared `stdlib/src` source root is used (ADR-0010 section 2).
- Findings / open questions added to docs/open-questions.md: Q171, Q172, Q173
- Verification: `./gradlew check :stdlib:checkStdlib e2eTest :cli:test` -> BUILD SUCCESSFUL (143 golden/debug cases, 4 e2e passed); `./gradlew -PideProbe :ide-*:compileKotlin :stdlib:compileKotlin` -> no `e: file:` line except the deliberate error; `./gradlew ideStubs`, `goktRun` -> prints the expected io_writer output.
- User verification (2026-12-02): the docs/ide.md checklist was followed in IntelliJ by the user; resolution, navigation, completion, the type error and the `gokt run io_writer` run configuration work. The golden criterion moved to S8-04.
