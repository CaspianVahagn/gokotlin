# P-186 · `go.work` written by `gokt init --workspace` / `gokt add` lists a `go` line older than its modules (GK-049)

| Field | Value |
|---|---|
| Stage / WP | genki findings, post 0.5.0-alpha (2026-12-10) |
| Depends on | P-169, P-170 |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | genki `docs/gokotlin-findings.md` GK-049 (reproduced 2026-12-10 with go1.27.2: `module . listed in go.work file requires go >= 1.26.0, but go.work lists go 1.26`) |

## Goal
`go.work` always lists the highest `go` directive of the modules it uses, so plain `go build` / `go vet` / gopls accept the workspace.

## Scope
- in: `gokt init --workspace`, `gokt add app|lib`, P-170's created `go.work`: compute the `go` line as the maximum of the listed modules' `go` directives (`1.26.0` > `1.26`, Go's version ordering), and raise it when a module with a newer line is added
- in: JVM CLI and native launcher identical (`launcherCheck`)

## Acceptance criteria
- [ ] test: a module with `go 1.26.0` added to a workspace gives `go 1.26.0` in `go.work`, and `go build ./...` inside the module works with GOWORK on
- [ ] refusal / idempotence rules of P-169 kept
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
