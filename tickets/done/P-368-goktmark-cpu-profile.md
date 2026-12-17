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

## Completion note
- Date: 2026-12-17
- Summary: CPU profiles of goktmark and upstream goldmark v2.2.0 on `_data.md` and README `-gfm` (1500 ops each; new upstream harness `goktmark/build/prof/up`, untracked), compared with `pprof -top -cum`, `-list`, `-peek`, `-focus` and `-gcflags=-m=2`. Research note `docs/research/2026-12-goktmark-cpu-profile.md`: method, top 20 of all four profiles, ten causes with percentages and fix side. Compiler / rt causes: `rt.As|Is|AsOrNil` not inlinable and on the uncached assertion path (P-369, 3-4 %), smart cast with `else` re-asserts (P-370, 1.5-3 %), `rt.NotNil` of an interface (P-371, 2-2.5 %), `rt.Must` not inlined (P-372, 1 %), the `Write` bridge closure (P-373, 0.5-1 %), nullable multi-field value class result as `rt.Opt` (P-374, 1-1.5 %). Together 11-13 % of goktmark's CPU, about half of the gap on `_data.md`; the rest is spread thin (no single pattern). Port-side suggestions and two owner decisions (fixed-size arrays, bridge omission) are in the note.
- Deviations from ticket/spec: none. The profiling machine was busy (load 2.7 to 5.7), so only profile percentages are used; the scratch experiments are directional.
- Findings / open questions added to docs/open-questions.md: none (tickets P-369..P-374 instead).
- Verification: no code changed; repros built with `gokt build` (v0.11.0-alpha) in `/tmp/p368/repro`, Go quoted in the tickets taken from there.
