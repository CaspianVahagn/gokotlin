# P-381 · Loops and slice fields in a shape Go's bounds-check elimination understands (measure first)

| Field | Value |
|---|---|
| Stage / WP | post-POC (performance, from P-368 "spread thin" rest) |
| Depends on | — |
| Route | research -> major |
| Spec | `docs/research/2026-12-goktmark-cpu-profile.md` ("What the profile does not explain") |

## Goal
Byte- and list-walking loops of generated Go carry no more bounds checks and slice-header loads than the equivalent hand-written Go.

## Scope
- in, phase 1: `go build -gcflags=-d=ssa/check_bce` over goktmark's `gen/` and goldmark's sources; list the checks goktmark has and upstream does not, by generated pattern (e.g. `for (i in b.indices)` not `for i := range b`; `MutableList` field `*[]T` read through the pointer per iteration (`*p.openedBlocks`); length not hoisted; `b[i]` after an `i < b.size` test that Go cannot connect). Research note with counts and a ranked list.
- in, phase 2: emitter changes for the top patterns (range loops, a local copy of a slice read from a field inside a loop when the loop body does not write that field, ...).
- out: fixed-size arrays (P-380).

## Acceptance criteria
- [x] research note: bounds checks per hot function, goktmark vs goldmark.
- [ ] (won't fix, see completion note) phase 2: goldens per pattern; check_bce count of goktmark's `parser` / `text` packages down; bench A B B A on an idle machine.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Completion note (2026-12-17)

Phase 1 done, phase 2 closed as won't fix (owner, 2026-12-17).

- Research note `docs/research/2026-12-goktmark-bounds-checks.md` (commit bc0bb89f): `-d=ssa/check_bce` counts 525 sites in goktmark's `gen/` against 391
  in goldmark. +96 come from 256-entry lookup tables that are slices (26 direct, 70 through inlined helpers such as `util.IsSpace` and `EscapeHTMLByte`);
  +26 from the port's own `SegmentList.at` reads (4 per `setPos`); 7 from `(*openedBlocks)[i]` in `parseBlocks` (correct: the loop body may change the list);
  3 in `rt.CopyInto`. Plain `b[i]` 209 vs 199, slicing 140 vs 173 (goktmark fewer).
- The loop shapes the ticket suspected already prove: `for (i in x.indices)` and `0 until x.size` give loops Go's prove pass handles, the length is already
  a local, the `ByteArray` nil prologue adds no check.
- Phase 2 (emitter changes for loop shapes): won't fix, nothing left to change in the emitter. The table sites move to P-380 (fixed-size arrays, ADR-0056
  draft), whose acceptance criteria already include the `check_bce` check in `parseBlock`. The port-side sites belong to goktmark.
- CHANGELOG Won't fix row added.
- No code change; verification: the commands in the research note's "Reproduce" section.
