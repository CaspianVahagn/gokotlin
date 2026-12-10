# P-179 · A program with `dependencies:` gets a complete `go.mod`/`go.sum` (GK-041)

| Field | Value |
|---|---|
| Stage / WP | genki findings 2026-12-10 (second wave) |
| Depends on | — |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-041"; `cli/.../Dependencies.kt`, ADR-0045 |

## Goal
After `gokt build`, `go build ./gen/cmd/<program>` works without a manual `go mod tidy`.

## Scope
- in: when gokt adds the dependency's requires, also write indirect requires and `go.sum` (`go mod tidy` or `go get` of the added modules)
- in: offline behaviour and its error message documented

## Acceptance criteria
- [ ] e2e or CLI test: an app with `dependencies: - path: ..` whose library requires a third-party Go module builds with `go build` right after `gokt build`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Source: GK-041. Read the finding in full for the repro, the actual output and the suggested fix.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
