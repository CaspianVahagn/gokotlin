# P-136 · Owner-run checks and deferred tooling follow-ups

| Field | Value |
|---|---|
| Stage / WP | post-POC, open-questions triage 2026-12-08 (split from P-134) |
| Depends on | — |
| Route | drone (checks are the owner's, the tooling item is scout) |
| Spec | docs/open-questions.md (Q171, Q176, Q177, Q179, Q189, Q222, Q229, Q246, Q318, Q319, Q354, Q390, Q391, Q392, Q393, Q394, Q398, Q421), [docs/ide.md](docs/ide.md), [docs/release.md](docs/release.md), [docs/ci.md](docs/ci.md) |

## Goal
Keep the rows that wait for a manual check or a decision by the owner in one place, so that no open-question row points at a finished ticket without a live owner step.

## Scope
- in: the manual IntelliJ checks (GUI, sync, breakpoint type, IDE pinning), the first CI run and the first release steps that the owner runs, and the `gokt serve` per-user daemon named in Q318/Q319 (P-51 follow-up, ADR-0032).
- out: any code change that a check turns up (a new ticket per finding).

## Acceptance criteria
- [ ] each listed row has its owner step written down in docs/ide.md, docs/ci.md or docs/release.md, or is closed by the check
- [ ] the `gokt serve` decision (build it, or drop it with the reason) is recorded in ADR-0032
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- The IntelliJ rows (Q171, Q176, Q177, Q189, Q246) need a manual run of the sample in IntelliJ, see docs/ide.md "Manual verification".
- Q390..Q398 and Q421 need the owner's first CI run (Woodpecker, docs/ci.md).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
