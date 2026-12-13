# P-277 · `gokotlin.httptest` phase 1: serve, serveJson, bodyText, withTestServer (spec 08 §6)

| Field | Value |
|---|---|
| Stage / WP | stdlib workflow DSLs (spec 08, owner review 2026-12-13) |
| Depends on | — |
| Route | scout |
| Spec | docs/spec/08-stdlib-dsls.md#6-testing--nethttphttptest--gokotlinhttptest-and-gokotlintesting |

## Goal
In-process HTTP handler tests without a socket, as a library package `gokotlin.httptest` (phase 1, no compiler work).

## Scope
- in: `handler.serve(method, path, body?)` returning the recorder, `serveJson`, `bodyText` (recorder and `*http.Response`), `withTestServer(h) { url -> }` (block-scoped, `defer srv.Close()`); docs page with the middleware example
- out: `t.testServer` and subtests (P-285), an HTTP client DSL (P-292)

## Acceptance criteria
- [ ] golden `httptest_dsl` + an e2e `go test` app (as `http_dsl`) that uses it from a Kotlin test
- [ ] expected Go as in §6.3
- [ ] docs page + `docs/dialect.md`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
kotlin.test stays the assertion API (ADR-0031). Package name per §7.3 #1.
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.
