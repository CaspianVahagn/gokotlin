# S8-09 · IntelliJ plugin: gokotlin breakpoints, debug and run actions

| Field | Value |
|---|---|
| Stage / WP | S8.4 / S8.5 (plan), v0.2 tooling |
| Depends on | S8-08, S8-06 |
| Route | scout |
| Spec | ADR from S8-08 (IDE debugging); docs/adr/0010-ide-analysis-model.md; docs/debugging.md |

## Goal
In IntelliJ, a click in the gutter of a gokotlin `.kt` file sets a breakpoint that stops the running Go program, and `fun main` has Run / Debug icons.

## Scope
- in: plugin project `intellij-plugin/` (IntelliJ Platform Gradle Plugin 2.x), built and run in a sandbox IDE (`runIde`)
- in: a line breakpoint type for `.kt` files of gokotlin modules (detected from the S8-06 Gradle model), sent to Delve as `file.kt:line`
- in: a debug session: either reuse the Go plugin's Delve process (optional dependency on the Go plugin) or a small Delve JSON-RPC/DAP client of
  our own; the choice follows the S8-08 ADR (no-plugin answers) and goes into a new ADR
- in: Run and Debug gutter icons on `fun main` (run configuration type "gokotlin" calling `gokt run` / `gokt debug`)
- in: suppress the JVM Kotlin breakpoint type and "Configure Kotlin in project" prompts in gokotlin modules
- out: the complete breakpoint and stepping feature set (conditional, logpoints, method and exception breakpoints, step filters, renderers): S8-11; gokotlin diagnostics in the editor (a later ticket), stub regeneration on `go.mod` change (later), Marketplace publishing (S8-10)

## Deliverables
- `intellij-plugin/` (new), ADR (new), `docs/ide.md` / `docs/debugging.md` sections

## Acceptance criteria
- [ ] in the sandbox IDE: breakpoint in `tests/e2e/io_writer/src/main/kotlin/Main.kt`, Debug on `fun main` stops there; locals and step over work
- [ ] Run on `fun main` prints the program output
- [ ] plugin tests (IntelliJ test framework) for the breakpoint type (`canPutAt` in gokotlin modules only) and the run configuration producer
- [ ] supported IDE version range declared (`sinceBuild`/`untilBuild`) and recorded in docs/ide.md
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
The IDE platform API changes per release: keep the plugin small and pin the tested range; this is the maintenance cost named in S8-05.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
