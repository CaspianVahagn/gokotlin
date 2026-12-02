# S8-08 · `gokt debug` + spike: attaching JetBrains IDEs to Delve with `.kt` breakpoints

| Field | Value |
|---|---|
| Stage / WP | S8.5 (plan), v0.2 tooling |
| Depends on | S8-01 |
| Route | research → drone |
| Spec | docs/debugging.md; docs/spec/02-go-ast-and-emitter.md (line emission, Q3); gokotlin-implementation-plan.md §S8 (S8.5) and risk table ("verify GoLand early") |

## Goal
Debug a gokotlin program at its `.kt` lines from the command line and from an IDE, and find out what JetBrains IDEs can do without a plugin.

## Scope
- in: `gokt debug [--listen :2345] [--break File.kt:line]... [-- args]`: build with `-gcflags=all=-N -l` and absolute `//line` paths
  (`--line-paths=absolute`, not used for committed goldens), start `dlv exec --headless --api-version=2 --accept-multiclient --listen ...`,
  print the attach instructions; `gokt build --debug` for the build part alone
- in (spike): with GoLand and with IntelliJ Ultimate + the Go plugin, a "Go Remote" configuration attached to `gokt debug`:
  1. does a stop at a Delve breakpoint (`--break Main.kt:12`) open and highlight the `.kt` line?
  2. can a breakpoint be placed by clicking in a `.kt` file, and is it sent to Delve?
  3. do step over/into, locals, watches and the frames view work with `.kt` positions?
  Record the answers in an ADR; they decide the scope of S8-09.
- in: VS Code `launch.json` template (attach and launch) in `docs/debugging.md`
- out: the IntelliJ plugin itself (S8-09)

## Deliverables
- `cli/.../Debug.kt` (new), `Driver`/`IrToGo` option for absolute line paths if not reachable from the CLI yet
- `docs/adr/NNNN-ide-debugging.md` (new) – spike answers 1-3 per IDE
- `docs/debugging.md` – `gokt debug`, GoLand / IntelliJ attach steps, VS Code template; `.run/` attach config for `tests/e2e/io_writer`

## Acceptance criteria
- [ ] `gokt debug --break Main.kt:<n>` on `tests/e2e/io_writer` stops at that line (scripted Delve client test, as in `tests/debug`)
- [ ] the spike questions 1-3 are answered for GoLand and IntelliJ+Go with evidence (manual, screenshots or transcript)
- [ ] `./gradlew check e2eTest` green
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Delve resolves `file.kt:line` through the `//line` directives (Q3, Q9: works with relative and absolute paths; absolute gives the source listing).
- `dlv` is looked up on PATH, then `$(go env GOPATH)/bin/dlv` (as the debug test stage does).
- Inlined code maps to the call site (docs/debugging.md "Inlined code"): stepping into an inline function is not possible; say so in the docs.

## Progress note (2026-12-02) -- ticket stays in tbd/: IDE spike pending user verification
- Done: `gokt build --debug`, `gokt debug [--listen] [--break File.kt:N]... [-- args]` (`cli/.../Debug.kt`, `Main.kt`, `Gokt.build(debug = true)` -> absolute `//line` paths via `Driver.compile(linePaths)`); `DebugTest` (scripted JSON-RPC Delve client on `tests/e2e/io_writer`: stop at `Main.kt:20` with the absolute `.kt` path, `next` -> 21, client breakpoint at 22; skipped without dlv); Gradle `goktDebug`; `.run/gokt debug io_writer.run.xml`, `.run/attach io_writer (Go Remote).run.xml` (type/factory ids read from the Go plugin classes, attributes unverified); `docs/debugging.md` (`gokt debug`, VS Code launch/tasks templates); `docs/adr/0011-ide-debugging.md`.
- Criteria: [x] scripted stop at the `.kt` line; [ ] spike questions 1-3 for GoLand and IntelliJ+Go (ADR-0011 has the Delve evidence, the static analysis of `DlvBreakpointType`, and the manual steps; answers marked pending user verification, Q175); [x] check / e2eTest green (see verification below); [x] Definition of Done.
- When the user has run the steps: fill the table of ADR-0011, then add the Completion note below and `git mv` the ticket to tickets/done/ and tick it in tickets/README.md.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result

## Completion note
- Date: 2026-12-02
- Summary: `gokt build --debug` / `gokt debug` (cli/.../Debug.kt: `-gcflags=all=-N -l`, absolute `//line` paths, headless Delve, `--break File.kt:N`, `--listen`), scripted JSON-RPC test `DebugTest`, Gradle `goktDebug`, `.run/` configs, VS Code templates in docs/debugging.md, ADR-0011.
- Deviations: the spike was answered by the user in GoLand (IntelliJ + Go plugin shares the Go plugin's debugger, not checked separately). The shared `Go Remote` XML was not checked.
- Findings: Q175 resolved: stop at a `.kt` line opens and highlights it, locals and frames work; gutter clicks in `.kt` create no breakpoint, only `--break` breakpoints stop -> S8-09 needs its own breakpoint type.
- Verification: `./gradlew check :stdlib:checkStdlib :cli:test e2eTest` green (DebugTest ran with dlv 1.27.2); manual GoLand attach by the user, 2026-12-02.
