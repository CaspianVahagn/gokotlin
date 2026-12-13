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

## Completion note (2026-12-13)
- Summary: `stdlib/ext/exec/Exec.kt` (header gains `bufio syscall time`): `Cmd.forEachOutputLine { }` (`StdoutPipe`, `Start`, scanner loop, `Wait`; the process is killed and waited for when the block throws or the scanner fails, a scanner error is thrown before the `Wait` error, `GoError.exitCode` reads the exit) and `Cmd.terminateGracefully(grace)` (`cmd.cancel = { process!!.signal(SIGTERM); null }`, `waitDelay = grace`). U4 holds through P-287: the lambda is a plain `func() error` literal.
- Tests: golden `exec_stream` (lines, no trailing newline, non-zero exit after lines, a throwing callback with the process waited for, SIGTERM handled, SIGTERM ignored and killed after the grace period); synchronised on helper output lines, run 3 times in a row.
- Docs: `docs/dialect.md` section "Processes: gokotlin.exec". Docs-site page left to the sentinel.
- Findings: Q725..3 in `docs/open-questions.md` (readability, P-291).
- Deviations: none. A handled SIGTERM with exit 0 still makes `Wait` throw `context canceled` (Go rule).
- Verification: `goldenTest -Pcase=exec_stream` (3x), `exec_dsl`, `go_func_type_error_result`, `:stdlib:checkStdlibExt` pass.
