# P-35 · Coroutine gate: `-race` on every case, traces, debugger frames, docs and e2e

| Field | Value |
|---|---|
| Stage / WP | S7.8 (plan) |
| Depends on | P-29, P-30, P-32, P-33, P-36 |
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
- [x] `./gradlew goldenTest` and `./gradlew e2eTest` green; every coroutine case under `-race`
- [x] the trace of an exception from a child lists the child's Kotlin frames with `.kt` lines
- [x] the debugger shows no `ctx` variable in suspend frames (unit test of the renderer)
- [x] Open decisions of ADR-0029 that this ticket touches are answered by the owner (ADR status Accepted or amended)
- [x] Definition of Done (CLAUDE.md) satisfied; coroutine golden cases carry the `.race` marker and are deterministic

## Notes
Plan M5 ("coroutine-style HTTP fan-out on goroutines") is the acceptance story.

## Completion note
- Date: 2026-12-03
- Summary: **`-race`:** every coroutine golden that runs has the `.race` marker (only the diagnostic `.err` cases `suspend_unsupported`, `channel_*_unsupported` have none, they do not run); `go test -race ./...` of `rt` green. **e2e `tests/e2e/coroutine_fanout/`:** package `fanout` (`Main.kt`), an `httptest` server with three shards, a slow handler that waits for the client's context and a broken one; `async` / `awaitAll` fan-out, `withTimeoutOrNull` giving up on the slow shard (the server sees the client go), a failing shard cancelling the sibling's in-flight request inside `coroutineScope`; `fanout_test.go` runs `fanout.Report()` 3 times under `go test -race` (E2eRunner runs `-race` for projects with `*_test.go`). `ideStubs` + `-PideProbe :ide-e2e-coroutine_fanout:compileKotlin`: no `e: file:` line (the `ClosedRange` failure is the expected one). **Trace:** golden `coroutine_trace` (`.panic`): an uncaught exception of a `launch` child inside `coroutineScope` shows `Step (…kt:9)`, `Worker (…kt:13)`, `main (…kt:20)`, no rt frames. **Debugger (intellij-plugin):** `GoktValues.frameVariables` hides a parameter `ctx` of type `context.Context` and shows the `_this<n>` scope receiver of a coroutine lambda as `this`; `GoktFrames.isCoroutineBuilder` + `StepFilter` rule 1: a Step Into that lands in `rt.RunBlocking*`, `(*Scope).Launch`, `Async*`, `CoroutineScope*`, `SupervisorScope*`, `WithTimeout*`, `WithContext*`, `NewFlow`, `Produce*` goes on stepping (glue) instead of stepping out; two new tests in `GoktLogicTest`. **Docs:** `docs/dialect.md` has a Coroutines overview (task table, `Chan` vs `Channel` comparison, gate, traces, debugger, not provided) in front of the sections and the channel section links to it; `docs/debugging.md` row "coroutines"; ADR-0029: "Open decisions" is now "Decisions", amendments for P-36 and P-35.
- Deviations from ticket/spec (+ ADR link): the e2e is checked by a Go test with the report string (not `expected.out`) so that `-race` applies; the "goroutine list check" is covered by the existing rule (goroutines in `.kt` code are listed, Q249), no new code. The ADR status was already Accepted. ADR-0029 amendment P-35.
- Findings / open questions added to docs/open-questions.md: Q280 (trace goldens cannot assert absence), Q281 (debugger coroutine rules not run against a real Delve session).
- Verification: `./gradlew check :stdlib:checkStdlib :cli:test e2eTest` BUILD SUCCESSFUL (golden 249 passed, e2e 6 passed); `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)` ok; `PATH=$PATH:$HOME/go/bin ./gradlew -p intellij-plugin test buildPlugin` BUILD SUCCESSFUL (GoktLogicTest 17 tests, DebuggerTourTest not skipped); `-PideProbe :ide-e2e-coroutine_fanout:compileKotlin` zero `e: file:`; `goldenTest -Pcase=coroutine_trace --rerun-tasks` 5 times PASS, `e2eTest -Pcase=coroutine_fanout` 3 times PASS.
