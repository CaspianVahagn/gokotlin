# P-180 · `import gokotlin.concurrent.Chan` names where `Chan` lives (GK-044)

| Field | Value |
|---|---|
| Stage / WP | genki findings 2026-12-10 (second wave) |
| Depends on | — |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-044"; P-162 completion note |

## Goal
`Chan` is declared in package `kotlin` and needs no import; an import by name from `gokotlin.concurrent` should say so instead of `Unresolved reference`.

## Scope
- in: the unresolved-import hint table (`LibraryNames`, P-162) maps `Chan`, `go`, `defer`, `select` to `kotlin` (no import needed)
- in: verify every public declaration of `gokotlin.concurrent` imports by name

## Acceptance criteria
- [ ] diagnostic golden: `import gokotlin.concurrent.Chan` gives a message that `Chan` needs no import
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Source: GK-044. Read the finding in full for the repro, the actual output and the suggested fix.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
