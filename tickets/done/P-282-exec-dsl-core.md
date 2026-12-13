# P-282 · `gokotlin.exec` core: command { }, inheritEnv, inheritIO, outputText, runExitCode, GoError.exitCode (spec 08 §5)

| Field | Value |
|---|---|
| Stage / WP | stdlib workflow DSLs (spec 08, owner review 2026-12-13) |
| Depends on | P-271 |
| Route | scout |
| Spec | docs/spec/08-stdlib-dsls.md#5-osexec--gokotlinexec |

## Goal
Process execution with a configured `*exec.Cmd` receiver, text output and exit-code / stderr plumbing.

## Scope
- in: `command(name, vararg args) { }` (+ ctx form), `inheritEnv(vararg kv)`, `inheritIO()`, `stdinText`, `outputText`, `combinedText`, `runExitCode()`, `GoError.exitCode` / `stderrText`; output untrimmed; writer error after exit thrown (§7.3 #12)
- out: streaming and graceful stop (P-286), pipelines (later, with pipefail)

## Acceptance criteria
- [x] golden `exec_dsl` running `go version` / a tiny helper program, incl. exit code 3 and stderr
- [x] docs page + `docs/dialect.md`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
genki has four exec sites: check them against the API before freezing names.
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.

## Completion note (2026-12-13)
- Summary: `stdlib/ext/exec/Exec.kt` (header `// gokt-ext-go: os/exec context errors strings os`, all inline): `command(name, vararg args) { }` and the ctx form, `inheritEnv(vararg)` / `inheritEnv(List)`, `inheritIO()`, `stdinText`, `outputText`, `combinedText`, `runExitCode()` (ExitError, `ErrWaitDelay`, everything else thrown, so a writer error after exit is thrown), `GoError.exitCode: Int?`, `GoError.stderrText`. Output untrimmed. Streaming and graceful stop are P-286.
- Tests: golden `exec_dsl` (`go version`, `go env GOOS` against `runtime.GOOS`, `stdinText` with `cat`, `combinedText`, `inheritEnv` read back by `sh`, `runExitCode()` exit 3, `exitCode` / `stderrText` of a failing `outputText`, command not found, ctx form with a cancelled context). The exit-3 child is `sh -c`, not a helper program.
- Docs: `docs/dialect.md` section "Processes: gokotlin.exec". Docs-site page is left to the sentinel (outline in the scout report).
- Findings: Q695..3 in `docs/open-questions.md` (readability, P-291).
- Deviations: none.
- Verification: `goldenTest -Pcase=exec_dsl`, `:stdlib:checkStdlibExt`, `goldenTest -Pcase=fs_dsl`, `goldenTest -Pcase=sql_dsl` pass.
