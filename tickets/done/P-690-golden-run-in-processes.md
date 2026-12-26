# P-690 · A golden run over several processes

| Field | Value |
|---|---|
| Stage / WP | S0 (tests), 0.21.0-alpha |
| Depends on | S0-06, P-401 |
| Route | sentinel (owner's request, 2026-12-27) |
| Spec | docs/spec/07 (golden case flow) |

## Goal
`goldenTest` and `goldenProdTest` use the machine: the frontend compiles one case at a time per process (Q27), so a run took 22 to 27 minutes with the processors 77 % idle.

## Acceptance criteria
- [x] A full run is split over processes; the same cases, checks, order and summary; `-PgoldenJobs=<n>`, `1` is the run in one process
- [x] A process that crashes or leaves a case out makes that case FAIL (`GoldenShardsTest`)
- [x] The number of processes follows free memory and processors, at most four
- [ ] Time of both full runs in the Completion note

