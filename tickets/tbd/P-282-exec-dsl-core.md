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
- [ ] golden `exec_dsl` running `go version` / a tiny helper program, incl. exit code 3 and stderr
- [ ] docs page + `docs/dialect.md`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
genki has four exec sites: check them against the API before freezing names.
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.
