# P-292 · `gokotlin.http` client part: client { baseUrl }, get/post with text or JSON target (spec 08 OQ2)

| Field | Value |
|---|---|
| Stage / WP | stdlib workflow DSLs (spec 08, owner review 2026-12-13) |
| Depends on | P-276, P-277 |
| Route | scout |
| Spec | docs/spec/08-stdlib-dsls.md#owner-questions-open |

## Goal
A small HTTP client in `gokotlin.http` over `net/http`, using the JSON target form.

## Scope
- in: `client { baseUrl = ..; timeout = .. }`, `get(path)` / `post(path, body)` returning text, `get(path, User())` decoding into a target (not `get<List<User>>()`); errors as `GoError` incl. status
- out: retries, middleware

## Acceptance criteria
- [x] e2e against an `httptest` server (P-277)
- [x] docs page `interop` / http section
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Owner answer OQ2 2026-12-13: yes, as its own ticket after json and httptest.
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.

## Completion note (2026-12-13)
- Summary: `gokotlin.http` client in `stdlib/ext/http/Http.kt`. `client { baseUrl; timeout }` returns an `HttpClient` (the Go type `rt.HTTPClient`, `rt/httpclient.go`; an extension is all-inline and `GoError` has no Kotlin constructor, so the type and its status error `rt.HTTPStatusError` are Go, precedent `rt.Group`). `get(path)`, `get(path, target)` (class, `Map`, `List`), `post(path, body, contentType)`, `postJson(path, value[, target])`, each with a ctx-first twin; `GoError.httpStatus` / `httpBody`. `rt.HTTPClient.Fetch` does request, status check (non-2xx closes the body and returns `*HTTPStatusError`), read and close in Go, so the generated Go has no `defer`/`recover`. `rt.JoinURL` joins base and path with one slash.
- Tests: e2e `http_client` (text get, post with content types, JSON into class with default kept, Map and List, postJson, 404 and 500 with status and body, baseUrl with and without slash, timeout, ctx form), golden `http_client`, `rt` `TestJoinURL`, `TestHTTPClientDo`.
- Docs: `docs/dialect.md` section "HTTP client". Docs site left to the sentinel.
- Deviations: ADR amendment not written (the rt Go type follows `rt.Group`); no `put`/`delete`, no Map/List target for `post`, no reified `get<T>()` (out of scope).
- Findings: Q728 .. Q732 in `docs/open-questions.md`.
- Verification: `e2eTest -Pcase=http_client`, `goldenTest -Pcase=http_client|http_dsl|http_dsl_server|httptest_dsl`, `:stdlib:checkStdlibExt`, `(cd rt && go vet ./... && go test ./...)`.
