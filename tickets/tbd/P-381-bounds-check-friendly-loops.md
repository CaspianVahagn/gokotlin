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
- [ ] research note: bounds checks per hot function, goktmark vs goldmark.
- [ ] phase 2: goldens per pattern; check_bce count of goktmark's `parser` / `text` packages down; bench A B B A on an idle machine.
- [ ] Definition of Done (CLAUDE.md) satisfied.
