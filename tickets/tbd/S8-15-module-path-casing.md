# S8-15 · Correct the identifiers to the real account `CaspianVahagn`

| Field | Value |
|---|---|
| Stage / WP | S8 (plan), v0.2 tooling; follow-up of S8-14 (ADR-0022 amendment) |
| Depends on | S8-14 |
| Route | drone |
| Spec | docs/adr/0022-v02-tooling-scope-and-identifiers.md (Amendment 2026-12-03); docs/spec/00-decisions.md T8 T22 T23 |

## Goal
The repository is https://github.com/CaspianVahagn/gokotlin. Every `github.com/caspian/gokotlin` becomes `github.com/CaspianVahagn/gokotlin` (exact casing), and every `io.github.caspian` group or plugin ID becomes `io.github.caspianvahagn`.

## Scope
- in: everything S8-14 touched (rt/bind `go.mod` and Go sources, stdlib templates, compiler, cli, tests incl. all golden `.go`, e2e `go.mod`, docs, README), the IntelliJ `plugin.xml` `<id>`, `intellij-plugin/build.gradle.kts` `group`
- out: history (ticket Completion notes in `tickets/done/`, ADR-0022's own text)

## Acceptance criteria
- [ ] `grep -rn "caspian/gokotlin\|io\.github\.caspian\b" --exclude-dir=build --exclude-dir=.git --exclude-dir=.gradle .` finds only history; mixed case is kept exactly (`CaspianVahagn`)
- [ ] golden `.go` changes are import paths only; full gate green; `rt` and `bind` vet/test green
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
