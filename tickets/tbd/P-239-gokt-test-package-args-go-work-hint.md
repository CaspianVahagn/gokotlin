# P-239 · `gokt test -- ./pkg/` narrows the packages; a hint when a parent `go.work` does not list the project (GK-084, GK-093)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave 2 (genki `docs/gokotlin-findings.md`, verified on master after 0.6.1-alpha, 2026-12-11) |
| Depends on | — |
| Route | major |
| Spec | `cli/.../Main.kt` test command (line ~268), `docs/` CLI reference |

## Goal
Go-style package arguments after `--` behave as in `go test`.

## Scope
- in: GK-084: when an argument after `--` is a package pattern (does not start with `-`, and is not the value of a flag that takes one, e.g. `-run X`, `-count 1`), it replaces the default `./...`; with none, `./...` stays. GK-093: when a `go.work` in a parent directory does not `use` the project directory, `gokt build` prints one warning naming the line to add (`go build` from that directory fails otherwise with a confusing `main module ... does not contain package`).
- out: rewriting `go.work`.

## Acceptance criteria
- [ ] CLI test: `gokt test -- -count=1 -race ./gen/a/` runs `go test ... ./gen/a/` only; `gokt test -- -run X` still runs `./...`
- [ ] CLI test: the go.work warning appears for an unlisted nested project and not for a listed one or one without a parent go.work
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Verified by reading `Main.kt:268` (`goArgs + listOf("./...")`).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
