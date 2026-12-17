# P-368 · goktmark CPU gap: profile both CLIs and ticket the hot spots

| Field | Value |
|---|---|
| Stage / WP | post-POC (performance) |
| Depends on | — |
| Route | scout (research: profile, no compiler change in this ticket) |
| Spec | ADR-0055 (struct values), `docs/research/2026-12-alloc-leak-smells.md` |

## Goal
Explain the throughput gap of goktmark v0.11.0-alpha against goldmark v2.2.0 (0.81x MB/s on `_data.md`, 0.73x on README `-gfm`) at the same allocation count (10828 vs 10625 allocs/op), and turn each generated-Go cause into a ticket.

## Scope
- in: `go test -cpuprofile` / `pprof -top -cum` of both CLIs on the bench inputs (goktmark `build/prof`, `scripts/bench.sh` inputs); diff of the hot functions' generated Go against upstream's (rt calls, interface dispatch, bounds checks, `rt.*` helpers in loops, copies of struct values, `inlinable` lost).
- out: fixes (one ticket per cause).

## Acceptance criteria
- [ ] research note `docs/research/2026-12-goktmark-cpu-profile.md` with the top 20 of both profiles and the attributed causes.
- [ ] one ticket per cause that the compiler or rt can remove; owner decision for the rest.

## Notes
Measured 2026-12-17, idle machine, goktmark `results/throughput.txt`. Benches only on an idle machine.
