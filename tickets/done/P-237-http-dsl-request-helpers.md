# P-237 · `gokotlin.http`: request-side helpers `r.json<T>(maxBytes)` and `r.query(name)` (GK-063)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave 2 (genki `docs/gokotlin-findings.md`, verified on master after 0.6.1-alpha, 2026-12-11) |
| Depends on | P-236 (`Request.URL` non-null) |
| Route | major |
| Spec | `stdlib/ext` http package (ADR of the http DSL), `docs/dialect.md` http section |

## Goal
The DSL has a counterpart to `ResponseWriter.json` for requests.

## Scope
- in: `inline fun <reified T> Request.json(maxBytes: Long = ...): T` (`MaxBytesReader` + `ReadAll` + `json.Unmarshal` into a fresh `T()`, Go error thrown), `Request.query(name): String?` (null when absent, `URL.Query().Has`).
- out: form decoding, multipart.

## Acceptance criteria
- [ ] golden or e2e with `httptest`: a JSON body decodes into a `@GoTags("json")` data class, an over-limit body throws, `query("limit")` returns the value / null
- [ ] docs: `docs/dialect.md` and the docs site's http page show the three helpers
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
genki's `api/Rest.kt` `readJson` / `pageParams` are the reference shapes.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `stdlib/ext/http/Http.kt` adds `inline fun <T : Any> Request.json(target: T, maxBytes: Long = 1L shl 20): T` (`io.ReadAll(http.MaxBytesReader(nil, r.Body, maxBytes))` + `json.Unmarshal` into `target`, Go errors thrown as `GoError`, returns `target`) and `inline fun Request.query(name: String): String?` (`r.URL.Query()`: `Get` when `Has`, else null). `Request.url` is non-null through P-236, so both need no `!!`. e2e `http_dsl` has a second server `newHelperServer()` (`POST /orders` with `r.json(Order(), 64)`, `GET /query`) and the Go test `TestRequestHelpers` (httptest recorder): decode into a `@GoTags("json")` data class with a default kept, a body at the limit, one over it ("http: request body too large"), invalid JSON, a wrong shape, and `query` returning the value, `""` and null. The game's middleware reads `r.url.path` without `!!`.
- Deviations from ticket/spec (+ ADR link): the signature is `r.json(target, maxBytes)`, not `r.json<T>(maxBytes)` into "a fresh `T()`". Kotlin cannot construct an instance from a (reified) type parameter. Decoding into a nil `*T` (Go allocates) would skip the Kotlin constructor defaults and could leave non-null class properties nil, a silent miscompile, so the caller passes the fresh object: `r.json(Order())`. `MaxBytesReader` gets `nil` as its `ResponseWriter` (the ticket's shape has no `w`). The docs' "three helpers" are shown as `r.json`, `r.query` and the stub's `r.url` / `r.pathValue`, next to the existing `w.json`. [ADR-0038](../../docs/adr/0038-stdlib-ext-sources.md) amendment P-237.
- Findings / open questions added to docs/open-questions.md: Q597 (no `ResponseWriter` given to `MaxBytesReader`).
- Verification: `./gradlew :cli:installDist e2eTest -Pcase=http_dsl` pass (`TestRequestHelpers`, 9 subtests; also run with `go test -v`, `go vet` clean); `./gradlew :stdlib:checkStdlibExt` and `StdlibExtCheckTest` pass; the `docs/dialect.md` example was compiled and run as a scratch golden (201 / 400 / `limit 5` / `limit 20`) and removed.
