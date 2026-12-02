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

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
