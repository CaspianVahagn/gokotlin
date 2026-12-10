# P-185 · Golden `export_suspend` is timing-dependent

| Field | Value |
|---|---|
| Stage / WP | follow-up, 2026-12-10 |
| Depends on | — |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | flaked once in the P-171 full build |

## Goal
The golden passes deterministically under load.

## Scope
- in: `launch { pause(...) }; yield(); job.cancelAndJoin()` prints nothing when the job never started; make the case wait for the job to start (a channel or latch) or assert something order-independent

## Acceptance criteria
- [ ] `goldenTest -Pcase=export_suspend` passes 20/20 under a parallel full `goldenTest`
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
