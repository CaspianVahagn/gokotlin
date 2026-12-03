# P-35 · Coroutine gate: `-race` on every case, traces, debugger frames, docs and e2e

| Field | Value |
|---|---|
| Stage / WP | S7.8 (plan) |
| Depends on | P-29, P-30, P-32, P-33 |
| Route | scout |
| Spec | docs/adr/0029-coroutines-on-goroutines.md (section 10) |

## Goal
Close S7: race-detector gate, readable traces and debugger frames for coroutines, the coroutine-style HTTP fan-out e2e app, user docs.

## Scope
- in: `.race` markers verified for all coroutine goldens, `go test -race` for the new rt files, an e2e app (M5: HTTP fan-out with `async` / `awaitAll` / `withTimeout`, httptest), trace check (child exception rethrown in the parent shows the child's frames; `rt` scope frames filtered), S8-11 renderer hides the synthetic `ctx`, step filter treats the rt builder closures as glue, goroutine list check, `docs/dialect.md` Coroutines chapter complete, `docs/debugging.md` note, ADR-0029 set to Accepted and "Open decisions" turned into "Decisions"
- out: virtual time (Open decision 9)

## Deliverables
- `tests/e2e/coroutine_fanout/`, trace golden `coroutine_trace`, plugin renderer / filter edit in the IntelliJ plugin module, docs

## Acceptance criteria
- [ ] `./gradlew goldenTest` and `./gradlew e2eTest` green; every coroutine case under `-race`
- [ ] the trace of an exception from a child lists the child's Kotlin frames with `.kt` lines
- [ ] the debugger shows no `ctx` variable in suspend frames (unit test of the renderer)
- [ ] Open decisions of ADR-0029 that this ticket touches are answered by the owner (ADR status Accepted or amended)
- [ ] Definition of Done (CLAUDE.md) satisfied; coroutine golden cases carry the `.race` marker and are deterministic

## Notes
Plan M5 ("coroutine-style HTTP fan-out on goroutines") is the acceptance story.
