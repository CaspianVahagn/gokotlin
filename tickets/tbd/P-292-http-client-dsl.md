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
- [ ] e2e against an `httptest` server (P-277)
- [ ] docs page `interop` / http section
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Owner answer OQ2 2026-12-13: yes, as its own ticket after json and httptest.
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.
