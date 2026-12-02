# S8-09 · IntelliJ plugin: gokotlin breakpoints, debug and run actions

| Field | Value |
|---|---|
| Stage / WP | S8.4 / S8.5 (plan), v0.2 tooling |
| Depends on | S8-08 (S8-06 dropped by the owner on 2026-12-02: gokotlin modules are detected from the ADR-0010 `:ide-*` setup) |
| Route | scout |
| Spec | ADR from S8-08 (IDE debugging); docs/adr/0010-ide-analysis-model.md; docs/debugging.md |

## Goal
In IntelliJ, a click in the gutter of a gokotlin `.kt` file sets a breakpoint that stops the running Go program, and `fun main` has Run / Debug icons.

## Scope
- in: plugin project `intellij-plugin/` (IntelliJ Platform Gradle Plugin 2.x), built and run in a sandbox IDE (`runIde`)
- in: a line breakpoint type for `.kt` files of gokotlin modules (detected from the ADR-0010 `:ide-*` setup, not from the S8-06 Gradle plugin: owner decision 2026-12-02; switch to the S8-06 model once it exists), sent to Delve as `file.kt:line`
- in: a debug session: either reuse the Go plugin's Delve process (optional dependency on the Go plugin) or a small Delve JSON-RPC/DAP client of
  our own; the choice follows the S8-08 ADR (no-plugin answers) and goes into a new ADR
- in: Run and Debug gutter icons on `fun main` (run configuration type "gokotlin" calling `gokt run` / `gokt debug`)
- in: suppress the JVM Kotlin breakpoint type and "Configure Kotlin in project" prompts in gokotlin modules
- out: the complete breakpoint and stepping feature set (conditional, logpoints, method and exception breakpoints, step filters, renderers): S8-11; gokotlin diagnostics in the editor (a later ticket), stub regeneration on `go.mod` change (later), Marketplace publishing (S8-10)

## Deliverables
- `intellij-plugin/` (new), ADR (new), `docs/ide.md` / `docs/debugging.md` sections

## Acceptance criteria
- [x] in the sandbox IDE: breakpoint in `tests/e2e/io_writer/src/main/kotlin/Main.kt`, Debug on `fun main` stops there; locals and step over work
- [x] Run on `fun main` prints the program output
- [x] plugin tests (IntelliJ test framework) for the breakpoint type (`canPutAt` in gokotlin modules only) and the run configuration producer
- [x] supported IDE version range declared (`sinceBuild`/`untilBuild`) and recorded in docs/ide.md
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
The IDE platform API changes per release: keep the plugin small and pin the tested range; this is the maintenance cost named in S8-05.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Progress note (2026-12-02, scout; ticket stays in tbd/: GUI criteria pending user verification)
- Date: 2026-12-02
- Summary: `intellij-plugin/` (standalone Gradle build, IntelliJ Platform Gradle Plugin 2.20.1, platform = the local IntelliJ IDEA 2026.2.3, `sinceBuild` 262 / `untilBuild` 262.*). Own `XDebugProcess` over Delve JSON-RPC v2 (`DelveClient`, `DelveSession`, `GoktDebugProcess`), `GoktLineBreakpointType` (priority 1000, gokotlin `.kt` code lines only), `GoktModules` detection (`go.mod` + `src/main/kotlin`, or `ide-*` module), run configuration type "gokotlin" with producer, `fun main` gutter marker and `GoktProgramRunner` (Run = `gokt run`, Debug = `gokt debug --listen 127.0.0.1:0` + auto attach), setting Tools | gokotlin. The Go plugin's debugger is not used (ADR-0012, evidence from the Go plugin jar).
- Deviations from ticket/spec (+ ADR link): own Delve client chosen (ADR-0012); Kotlin compiler arguments are not part of the detection, "Configure Kotlin in project" is not suppressible by public API and the JVM breakpoint is only outranked by priority (Q177, Q178).
- Findings / open questions added to docs/open-questions.md: Q177, Q178, Q179
- Acceptance: criteria 3 (plugin tests: `GoktBreakpointTypeTest`, `GoktRunProducerTest`) and 4 (range in `gradle.properties` and docs/ide.md) are met; scripted Delve tests `DelveSessionTest` (io_writer `Main.kt:20`, next -> 21, locals `out`/`w`, later breakpoint at 22; breakpoint set / cleared while a Go loop runs) pass. **Pending user verification (not ticked):** criterion 1 (sandbox Debug stops, locals, step over) and criterion 2 (Run prints the output): exact steps in docs/ide.md "Manual verification (pending user verification, S8-09)".
- Verification: `./gradlew -p intellij-plugin test buildPlugin` green; `./gradlew check :cli:test e2eTest` green.
- Fix 2026-12-02 (user GUI report: the `fun main` icon ran the Kotlin plugin's Gradle `:ide-e2e-io_writer:MainKt.main()`, `ClassNotFoundException: MainKt`): the platform ranks a configuration whose source element lies inside another's first; Kotlin's producer uses the `main` identifier, ours used the whole function. `GoktRunConfigurationProducer` now uses the name identifier and is preferred over / replaces non-gokotlin configurations; test `testGoktConfigurationIsPreferredOverKotlinProducers` (failed before the fix). Plugin tests 13/13 green.
- User GUI check 2026-12-02 (installed from disk in IntelliJ IDEA 2026.2, after the producer fix): the `fun main` icon runs the gokotlin configuration; Debug stops at the gutter breakpoint in `tests/e2e/io_writer/src/main/kotlin/Main.kt`. Not yet reported: locals `out`/`w`, Step Over 20 -> 21, breakpoint added while stopped, and the Q177 items (which breakpoint type the gutter picks, second Kotlin run icon, "Configure Kotlin" banner).

## Completion note
- Date: 2026-12-02
- Summary: `intellij-plugin/` (standalone Gradle build, IntelliJ IDEA 2026.2, builds 262.*): own Delve JSON-RPC client and `XDebugProcess`, `.kt` line breakpoint type for gokotlin modules, run configuration type "gokotlin" with producer and `fun main` gutter icons (Run = `gokt run`, Debug = `gokt debug --listen 127.0.0.1:0` + auto attach), setting Tools | gokotlin. Install-from-disk instructions in `intellij-plugin/README.md`.
- Deviations from ticket/spec (+ ADR link): S8-06 dependency dropped (owner); own Delve client instead of the Go plugin's (docs/adr/0012-intellij-plugin-debugger.md); detection without Kotlin compiler arguments (Q178); the "Configure Kotlin" banner is not suppressed by the plugin, but did not appear in the GUI check (Q177).
- Findings / open questions added to docs/open-questions.md: Q177, Q178, Q179
- Verification: `./gradlew -p intellij-plugin test buildPlugin` 13/13 green (incl. scripted Delve tests); `./gradlew check :cli:test e2eTest` green (143 golden/debug, 4 e2e). GUI (user, IntelliJ IDEA 2026.2, plugin installed from disk): Run prints the output; Debug stops at the gutter breakpoint at `Main.kt:20`, variables show `out` and `w`, Step Over 20 -> 21, a breakpoint added at 22 while stopped is hit; only the gokotlin Run icon shows (no Kotlin one); no "Configure Kotlin in project" banner; a breakpoint shows as a red dot in the gutter plus an inline dot in the line (accepted by the user; the lambda-vs-line choice is S8-11).
