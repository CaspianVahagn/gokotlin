# P-846 · Golden `coroutines_papercuts` without a race

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.2 |
| Depends on | - |
| Route | major |
| Spec | see scope |

## Goal
The golden gives the same output under any load.

## Scope
- On 2026-12-30 a full `goldenTest` printed `true` instead of `cancelled` in line 3; alone it passed 3 of 3 times. P-364 has seen it as well
- The program cancels a launched job after one `yield()` and expects that it has started. The job must say that it has started (a `CompletableDeferred`, a channel) before it is cancelled
- in: other golden and e2e programs with the same pattern

## Acceptance criteria
- [ ] 200 runs of the built program beside a load on all cores without a difference
- [ ] What the case tests (Q261) is still tested
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
