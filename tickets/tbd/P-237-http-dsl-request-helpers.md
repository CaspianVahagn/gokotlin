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
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
