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
- [x] cause identified with evidence, or ruled out as noise with A B B A numbers
- [x] follow-up ticket or won't-fix entry

## Completion note
- Date: 2026-12-19
- Summary: reproduced (A B B A, 4 runs each: `articles` p99 54..62 ms vs 29..31, `article` 19..20 vs 10.0..10.2; p50 better). Not GC (gctrace: fewer GCs than the reference, pauses < 0.1 ms). Cause: the port's read handlers run in `db.transaction { }` on a pool of one connection (`SetMaxOpenConns(1)`); the reference reads without a transaction. A freed connection goes to a random waiter (`database/sql` `TakeRandom`), so one wait per request gives a geometric tail (predicted p99 about 55 / 18.6 ms, measured 54..62 / 19..20), about 8 waits per request average out. E1: the reference with a `BeginTx` goes 30 -> 63 ms; E2: the port without the transaction goes 57 -> 30.6 ms and 19.6 -> 10.3 ms (= reference). Research note section "P-398: realworld p99 tail".
- Verdict: project-side, not gokotlin. Suggestion for the port's source: read handlers on `DB` (`Queries(DB)`), see the note. No compiler ticket. Won't-fix entry in `CHANGELOG.md` (not a gokotlin cost).
- Deviations: no `go tool trace` (E1/E2 made it unnecessary); work in `/tmp/p398-work/gokt-realword`, the owner's repo untouched (`git status` identical).
- Findings added: none (no Q rows).
- Verification: raw files in `/tmp/p398-results/`.
