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
- [x] 200 runs of the built program beside a load on all cores without a difference
- [x] What the case tests (Q261) is still tested
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

- Date: 2026-12-30
- Cause: as the ticket says. With 8 busy processes on the 4 cores of the program the old one missed `cancelled` in 2 of 200 runs.
- Summary: the job sends on a channel inside its `try` before it waits, and the parent receives before it cancels. `yield()` is still tested in `cancellation` and `flow`.
- The same pattern with a short `delay` in four more goldens, made the same way: `flow_emit_after_catch_shapes` (20 ms), `produce_failure` (20 ms, two places), `sequence_builder_catch` (100 ms), `cancelled_channel_operations` (50 ms). None of these failed in the load test; they relied on the time. No `.out` changed.
- Looked at and left: `cancelled_channel_operations` waits 200 ms for partners that have to wait on a channel, which a program cannot see (P-823); `channel_close_cause` prints the same whether its receivers have started or not; `launch_async` cancels a job that need not start; the time limits of `ctx_http`, `coroutine_fanout`, `concurrent_fanout` and `http_client` are the thing tested (200 to 300 ms for a request to a local server). The other e2e and interop programs signal the start or do not depend on it.
- Deviations: the load was 8 busy processes on 4 cores to which the program was bound, not all 16 cores: other lanes were testing.
- Verification: 200 of 200 runs of the new program right (built with `-race`, as the golden is); 60 of 60 for `flow_emit_after_catch_shapes`, `produce_failure`, `sequence_builder_catch`, 40 of 40 for `cancelled_channel_operations`. The new programs print the same on the JVM, but for the two `fin` of `sequence_builder_catch`, a known difference. on the final code of P-845 and P-846 together: full `goldenTest` 1278 passed, 0 failed; full `goldenProdTest` 1263 passed, 0 failed, 15 skipped; `:compiler:backend:test` 60, 0 failed; `:stdlib:checkStdlib` up to date (no input of it changed). Not run: `:compiler:driver:test`, `:compiler:frontend-bridge:test`, `e2eTest`, `launcherCheck`, `compareJvm`, the sample projects.
