# P-398 · Research: gokt-realword p99 tail about 2x the Go reference on list and detail reads

| Field | Value |
|---|---|
| Stage / WP | post-POC (performance, found in P-338 idle-machine run 2026-12-19) |
| Depends on | — |
| Route | research |
| Spec | docs/research/2026-12-alloc-leak-smells.md "Idle-machine results (2026-12-19)" |

## Goal
Find why gokt-realword's p99 latency is about twice the Go reference's on `articles` (55 ms vs 30 ms) and `article` (19.8 ms vs 10.3 ms) while p50 is 15 to 25 % better and `login` p99 is better.

## Scope
- in: GC traces (`GODEBUG=gctrace=1`), scheduler traces (`go tool trace`) of both servers under the same loadgen; compare query shapes (`Placeholders` / `IN (...)`, row scans) between the port and the reference; map hot or blocking sites to Kotlin via `//line`. Idle machine only; loadgen and server share the machine (state it).
- out: fixes (tickets from the findings; a project-side query issue is not a compiler ticket).

## Deliverables
- research note section (or new note) with traces, the cause, and either a compiler ticket or "project-side, not gokotlin".

## Acceptance criteria
- [ ] cause identified with evidence, or ruled out as noise with A B B A numbers
- [ ] follow-up ticket or won't-fix entry
