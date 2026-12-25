# P-547 · Comments inside a function body reach the generated Go

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-543 |
| Route | scout |
| Spec | docs/dialect.md |

Owner, 2026-12-25: all findings of gokt-physics belong to 0.20.0-alpha.

## Goal
The reasons that stand in a function body can be read in the Go file.

## Evidence (0.19.0-alpha; `~/development/gokotlin/gokt-physics/docs/gokotlin-findings.md`)
- PH-020 (Q1243): the KDoc of a declaration is the Go doc comment (P-247), a `//` comment inside the body is lost

## Scope
- in: probe first (at most half a day): line and block comments of the source by position (PSI or lighter AST in the bridge), attached to the next generated statement of the same function through its `//line` origin; deterministic; no change of the `//line` mapping; comments of inlined stdlib bodies do not appear; `--prod` as for the KDoc
- in: a comment without a statement of its own (at the end of a block, in code that is folded away) may be dropped, documented
- if the probe shows that it costs readability or build time: report and stop, owner decides

## Acceptance criteria
- [ ] Goldens for the evidence and for the cases that must stay as they are
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
