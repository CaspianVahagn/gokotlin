# P-178 · `gokt build` in a directory with `gokt.yaml` but no `go.mod` must not build the parent project (GK-040)

| Field | Value |
|---|---|
| Stage / WP | genki findings 2026-12-10 (second wave) |
| Depends on | — |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-040"; `cli/.../ProjectLayout.kt`, `launcher/src/main/kotlin/Project.kt` |

## Goal
The project root search stops at the first `gokt.yaml`; a missing `go.mod` there is a clear error.

## Scope
- in: CLI and native launcher identical (`launcherCheck`)
- in: print the resolved project root in `--verbose` and when it differs from the cwd

## Acceptance criteria
- [ ] CLI + launcher test: `app/` with `gokt.yaml` and no `go.mod` gives `gokt: app/gokt.yaml found but no go.mod in app/ ...` and exit 1; the parent `gen/` is untouched
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Source: GK-040. Read the finding in full for the repro, the actual output and the suggested fix.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
