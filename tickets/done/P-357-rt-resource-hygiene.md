# P-357 · rt resource hygiene: one `http.Client` per `HTTPClient`, popped deferred closures released, `Group` without `Wait`

| Field | Value |
|---|---|
| Stage / WP | post-POC (P-338 finding) |
| Depends on | P-338 (static part) |
| Route | drone |
| Spec | docs/research/2026-12-alloc-leak-smells.md |

## Goal
The three small retention / allocation spots that the P-338 review of `rt/` found are closed.

## Scope
- in: `rt/httpc/httpclient.go` `Do` makes `&http.Client{Timeout: c.Timeout}` per request: build it once (lazily, `sync.Once`, or in the constructor) and reuse it; `Timeout` stays read when the client is made (a changed `Timeout` field after the first request must still apply: decide, document, test).
- in: `rt/try.go` `RunDeferred`: `(*list)[:n-1]` keeps the popped closure (and what it captured) reachable until the function returns; set `(*list)[n-1] = nil` before shrinking.
- in: `rt/group.go` `NewGroup`: the group's context is released by `Wait` only; with a cancelable parent a group that is never waited on stays registered with it. Check which generated shape calls `NewGroup` (the `concurrent.group` helper, genki `dsl/Engine.go:228`) and that it always reaches `Wait` (also on a panic of the body: `defer`); document the contract in the doc comment, or add `defer g.cancel()` if the generated shape cannot guarantee it.
- out: coroutine `Scope` / `job` (reviewed, no leak).

## Deliverables
- the three rt changes with tests (`rt/httpc/httpclient_test.go`, `rt/try_test.go`, `rt/group_test.go`: e.g. a group whose body panics before `Wait` leaves the parent without children, `runtime.NumGoroutine` stable).

## Acceptance criteria
- [ ] `(cd rt && go vet ./... && go test ./... -race)` green; `./gradlew goldenTest` green.
- [ ] each of the three has a test that fails on the old code (client identity, popped slot nil, parent context children after a panicking group body).
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Low impact: no unbounded growth was found in P-338; these are hygiene.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-17
- Summary: (1) `rt/httpc/httpclient.go`: `Do` takes its `http.Client` from `sharedClient(c.Timeout)`, one client per timeout value (a mutex-guarded map, bounded by the distinct timeouts a program uses). Changed `Timeout`: the key is read at each request, so a change applies from the next request on; documented on `Do`. Tests `TestHTTPClientSharesClientPerTimeout`, `TestHTTPClientChangedTimeoutApplies`. (2) `rt/try.go` `RunDeferred` sets the popped slot to nil before shrinking the list; test `TestRunDeferredClearsPoppedSlots` (the slot of a running block is nil, and the backing array holds no closure after the run). (3) `rt/group.go`: new `Group.Release()` (cancel, then wait for the goroutines, no failure thrown). The generated shape of `group { }` is the inline stdlib function `group` in `stdlib/ext/concurrent/Concurrent.kt`, not `rt.NewGroup` + `Wait` in user code (the goldens `concurrent_*` show it). Both overloads are now `try { ...; g.wait() } finally { g.release() }`, so a panic before `wait` releases the group. Tests `TestGroupReleaseAfterPanic`, `TestGroupReleaseAfterWait`. The `NewGroup` doc comment states the contract: every group reaches Wait or Release.
- Deviations from ticket/spec (+ ADR link): the brief named three rt files; fix (3) also changes `stdlib/ext/concurrent/Concurrent.kt` (the `Group.release` binding and the two inline `group` functions). This changes the Go of every `group { }`: 5 goldens with the `Release` shape (`concurrent_group`, `concurrent_coroutine_interop`, `concurrent_named_imports`, `concurrent_suspend_bridge`, `ext_star_imports_together`), and the `group` callers of the other regenerated goldens. A `group { }` that ends normally behaves as before (Wait already cancelled). On a panic, Release cancels the goroutines and waits for them, as a Kotlin coroutine scope does, so a goroutine that ignores its context holds the panic. The "parent children" check of the ticket is observed through the cancelled context and the goroutine count, since the parent's children list is not accessible. The old-code failure is a compile error for the Release and sharedClient tests (new symbols) and a test failure for the RunDeferred slot test.
- Findings / open questions added to docs/open-questions.md: none (Release waiting on panic is a documented choice in its doc comment).
- Verification: `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)` pass; `:compiler:backend:test` pass; full `goldenTest` without update: 595 passed, 0 failed; `launcherSync` run (gokt/ diff in P-356).
