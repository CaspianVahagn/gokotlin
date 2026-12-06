# DOC-03 · Docs content: design decisions, the "why" behind the dialect

| Field | Value |
|---|---|
| Stage / WP | DOC (post-POC, documentation) |
| Depends on | DOC-01 |
| Route | scout |
| Spec | docs/open-questions.md, docs/adr/*, gokotlin-implementation-plan.md §2 (D1-D22), docs/spec/00-decisions.md, docs/dialect.md |

## Goal
Turn the scattered findings in `docs/open-questions.md`, the ADRs and the plan into readable pages that explain why each dialect rule in `docs/dialect.md` is the way it is.

## Scope
- in: `decisions/` pages grouped by theme (numbers and `Int` = 64 bit, names and visibility, classes and inheritance lowering, generics, nullability and pointers, collections and map keys, equality, exceptions and `try`, casts, Go interop and bindings, coroutines on goroutines, sequences, export to Go, tooling: warm compiler, launcher, `//line`), each with: the rule, the alternatives considered, why this one, the cost to the user, sources (Q-numbers, ADR links to the GitHub repo)
- out: feature tutorials (DOC-02)

## Acceptance criteria
- [ ] every rule D1-D22 and every accepted ADR is explained on some decision page
- [ ] every `resolved` / `drop` open question that changed user-visible behaviour is reflected (by Q number) on a page; internal-only rows may be skipped
- [ ] a `decisions/index` overview table: rule, one-line why, page link
- [ ] sources linked to `https://github.com/CaspianVahagn/gokotlin/blob/master/...`
- [ ] build green, `documentation-static/` refreshed

## Completion note
- Date: 2026-12-06
- Summary: 18 pages under `gokotlinDocs/src/content/docs/decisions/` (`index`, `numbers`, `strings`, `names-and-visibility`, `classes-and-inheritance`, `interfaces`, `generics`, `nullability`, `collections`, `equality`, `casts`, `exceptions`, `go-interop`, `sequences`, `coroutines`, `export-to-go`, `reflection`, `tooling`). Each page has the rule, why, alternatives considered, cost to the user and sources (ADR and Q links to the GitHub repo). `index` has the principles, a table of D1 to D22 and a table of ADR 0001 to 0038. 119 distinct Q numbers are cited. Snippets were taken from ADRs/dialect.md; the numbers, MutableList, string, data-class key and cast examples were run with `gokt-jvm run`.
- Deviations from ticket/spec (+ ADR link): none. Coverage of "every resolved/drop question that changed user-visible behaviour" is best effort by theme (119 of about 380 rows cited); purely internal rows (printer, harness, IDE/debugger internals, stdlib API gaps) were skipped. `documentation-static/` was not refreshed here (the brief forbids `pnpm run publish`).
- Findings / open questions added to docs/open-questions.md: none (see scout report: D19, D2/D4/D5/D8 have no recorded reason; plan D3/D13 differ from dialect.md).
- Verification: `DOCS_OUT_DIR=./dist-doc03 NODE_USE_SYSTEM_CA=1 pnpm astro build` green (29 pages); no em-dashes in `decisions/`; every D1..D22 and ADR 0001..0038 appears; internal links checked against the page list.
