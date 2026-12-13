# P-286 · `gokotlin.exec`: forEachOutputLine, terminateGracefully (spec 08 §5)

| Field | Value |
|---|---|
| Stage / WP | stdlib workflow DSLs (spec 08, owner review 2026-12-13) |
| Depends on | P-282, P-287 |
| Route | scout |
| Spec | docs/spec/08-stdlib-dsls.md#5-osexec--gokotlinexec |

## Goal
Stream a process's stdout line by line and stop it gracefully.

## Scope
- in: `forEachOutputLine { line -> }` (stdout only), `terminateGracefully(timeout)`; U4: a Kotlin lambda as `Cmd.Cancel` (`func() error`), needs X3 (P-287)
- out: a second (stderr) line callback, pipelines

## Acceptance criteria
- [ ] golden or e2e with a helper program printing lines and handling SIGTERM
- [ ] docs page section
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
—
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.
