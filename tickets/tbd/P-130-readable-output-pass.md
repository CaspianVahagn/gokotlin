# P-130 · Idiomatic Go output pass: collection chains, temporaries, wrappers

| Field | Value |
|---|---|
| Stage / WP | post-POC, open-questions triage 2026-12-08 |
| Depends on | — |
| Route | scout |
| Spec | docs/open-questions.md (Q215, Q217, Q431, Q432, Q442, Q443), CLAUDE.md Definition of Done |

## Goal
Common Kotlin shapes produce Go that a Go developer would write: no `var _t1; { result := ... ; _t1 = result }` blocks for collection chains, no lambda temporaries called once, no wrapper closures that only forward.

## Scope
- in: chained inline collection calls (`books.filter { }.map { }`) emit straight-line statements (`result := ...; for ...`, the next step reads the previous slice) instead of a block plus a temporary per step (found on the docs landing page "Kotlin in, Go out"); `use { w, r, next -> }` middleware without the `_t3 := func` temporary (Q432); a noinline lambda spliced in more cases (Q431); implicit receiver names (`_this_<type>`, Q442); `runSuspending(gctx) { f(id) }` as the plain call (Q443); discarded constructor calls and remaining dead statements (Q215, Q217)
- out: changes of semantics; anything needing a new ADR (ticket it)

## Acceptance criteria
- [ ] golden `readable_collection_chain` (the landing-page example: `books.filter { it.pages > 300 }.map { it.title }`) emits at most ~10 lines of Go with no `_t` temporary
- [ ] every re-blessed golden diff reviewed; `launcherSync` + `launcherCheck` green; landing page example re-generated in `../gokotlinDocs` (`src/content/docs/index.mdx`) and published
- [ ] each listed Q row set to `resolved (P-130)`, `drop` with the documented reason, or split into a follow-up ticket
- [ ] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
