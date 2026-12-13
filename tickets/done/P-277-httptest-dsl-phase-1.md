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
- [x] golden `httptest_dsl` + an e2e `go test` app (as `http_dsl`) that uses it from a Kotlin test
- [x] expected Go as in §6.3
- [x] docs page + `docs/dialect.md`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
kotlin.test stays the assertion API (ADR-0031). Package name per §7.3 #1.
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.

## Completion note
- Date: 2026-12-13
- Summary: `stdlib/ext/httptest/Httptest.kt` (package `gokotlin.httptest`, header `net/http net/http/httptest testing io strings bytes encoding/json`; the ext index is built from the directory, no registration): `Handler.serve` (no body / body, each with and without a `configure` block), `Handler.serveJson` (with and without block), `ResponseRecorder.bodyText()`, `Response.bodyText()`, `withTestServer(h) { srv -> }`. The forms are separate overloads because a default `configure = {}` emitted an empty closure. `serveJson` uses `encoding/json` directly (no dependency on `gokotlin.json`). Golden `httptest_dsl` (mux and middleware of `gokotlin.http` served in-process, serveJson, withTestServer with `Response.bodyText`); e2e `httptest_dsl` (Kotlin `@Test` class run by `go test -race`). Docs: `docs/dialect.md` "Testing handlers in-process".
- Deviations: the generated Go for `serve` is the shape of spec §6.3 (`NewRequest`, header sets, `NewRecorder`, `ServeHTTP`), plus the `rt.NonNil` wrappers of the nullable stubs (Q684). `Response.bodyText()` drops the close error and closes on every way out, at the price of a verbose recover closure in the Go (Q682). Docs-site page not created (owner/sentinel step).
- Findings: Q682..3 in docs/open-questions.md.
- Verification: `goldenTest -Pcase=httptest_dsl`, `e2eTest -Pcase=httptest_dsl`, `:stdlib:checkStdlibExt`, goldens `http_dsl`, `http_dsl_server`, `http_dsl_smoke`, `ext_star_imports_together` all pass.
