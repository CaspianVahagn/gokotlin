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
- [x] `goldenTest -Pcase=export_suspend` passes 20/20 under a parallel full `goldenTest`
- [x] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10
- Summary: the race was in the golden, not in rt: `launch { … }; yield(); job.cancelAndJoin()` cancels a job that may not have started yet, and `rt` (like kotlinx.coroutines) never runs the body of a job cancelled before it starts, so `cancelled` was missing under load. The job now sends on an unbuffered `Channel<Unit>` as the first statement of its `try`, and `main` receives before `cancelAndJoin()`: the cancellation always reaches the job inside `pause(60_000)` (`rt.Delay` throws on a cancelled context, also when the cancel comes before the timer starts). `tests/golden/export_suspend/export_suspend.kt` and its `.go` (line numbers shift by the added import); `.out` unchanged.
- Deviations from ticket/spec (+ ADR link): none. `yield()` is replaced by the receive (it was the timing assumption).
- Findings / open questions added to docs/open-questions.md: none
- Verification: 20 runs of the case (the golden runner, `--case export_suspend`, each in its own work dir) while a full goldenTest ran in parallel: 20/20 PASS, every run under load; the parallel full run 402 passed, 0 failed. `./gradlew build` see the P-184 commit (one gate run for the wave).
