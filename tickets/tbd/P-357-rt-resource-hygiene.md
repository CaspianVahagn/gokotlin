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
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
