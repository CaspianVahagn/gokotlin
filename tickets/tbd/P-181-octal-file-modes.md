# P-181 · Readable Go file modes: an octal form for `FileMode` (GK-045)

| Field | Value |
|---|---|
| Stage / WP | genki findings 2026-12-10 (second wave) |
| Depends on | — |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-045"; `docs/dialect.md` literals |

## Goal
Source can state `0600` readably and the generated Go shows `0o600`.

## Scope
- in: pick and document one form (ADR): a `0o600` literal accepted by the frontend, or a stdlib helper (e.g. `fileMode("0600")` or `perm(...)`) that folds to a constant
- in: the generated Go prints the octal form for `fs.FileMode` constants

## Acceptance criteria
- [ ] golden with `os.chmod(path, <mode 0600>)` emitting `0o600`
- [ ] docs `interop/` page shows the form
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Source: GK-045. Read the finding in full for the repro, the actual output and the suggested fix.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
