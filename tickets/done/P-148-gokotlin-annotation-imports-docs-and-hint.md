# P-148 · `gokotlin.*` annotations: imports in the agents reference, import hint in the diagnostic (GK-004)

| Field | Value |
|---|---|
| Stage / WP | docs + diagnostics, genki findings review 2026-12-10 |
| Depends on | — |
| Route | drone |
| Spec | `../gokotlinDocs/src/content/docs/reference/agents.md`, `docs/research/2026-12-genki-findings-review.md#gk-004` |

## Goal
Nobody writes `@GoTags` / `@GoEmbed` / `@GoName` without the import because an example left it out, and the error says which import is missing.

## Scope
- in: agents reference examples (line ~171-173: `@GoEmbed`, `@GoTags`) and any other docs-site example that uses a `gokotlin.*` declaration without its import; an `(import gokotlin.X)` hint on `Unresolved reference 'X'` when `X` is a public declaration of package `gokotlin` (or `gokotlin.concurrent`, `gokotlin.http`).
- out: making `gokotlin.*` a default import (would change name resolution for every project; needs an ADR if ever wanted).

## Deliverables
- `../gokotlinDocs/src/content/docs/reference/agents.md`: a line "annotations `GoTags`, `GoTag`, `GoName`, `GoEmbed`, `GoBuild`, `GoBlankImport` are in package `gokotlin`" and imports in the examples; `pnpm run publish` so `documentation-static/` is current
- diagnostic hint where the frontend diagnostics are rendered (`compiler/frontend-bridge` or driver); golden diagnostic case `unresolved_gokotlin_annotation`

## Acceptance criteria
- [ ] `@GoTags("json") data class X(...)` without import reports `... Unresolved reference 'GoTags'. (import gokotlin.GoTags)`
- [ ] grep of the docs site finds no `@Go<Name>` example without the matching import in the same snippet or a stated "needs import" line
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- `docs/dialect.md` and `interop/struct-tags.mdx` already show the import; the agents reference is the outlier that misled genki.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10
- Summary: `LibraryNames` (`compiler/frontend-bridge/.../frontend/LibraryNames.kt`) maps each public top-level name of the library packages to its package; it is derived at run time from the shipped `gokotlin-stdlib` and `gokotlin-ext` sources (so it cannot drift). `unresolvedLibraryName` in `compiler/driver/.../driver/Driver.kt` rewrites `Unresolved reference 'X'.` to `... (import gokotlin.X)` (both `import` forms for a name declared twice), chained after `unboundGoPackages` at the frontend diagnostic call. Docs: `../gokotlinDocs/src/content/docs/reference/agents.md` (a bullet naming the annotations and the hint, imports added to the `@GoEmbed`, `@file:GoBuild`, `@GoTags` lines), `interop/struct-tags.mdx` (the form list states its imports), `docs/dialect.md` struct-tags section. Golden `tests/golden/unresolved_gokotlin_annotation` (`.err`), unit test `compiler/driver/src/test/.../UnresolvedLibraryNameTest.kt`. Other `@Go<Name>` snippets of the site already import their annotation.
- Deviations from ticket/spec (+ ADR link): the name set is derived from the sources, not a fixed list. It also covers `gokotlin.sync` (public `WaitGroup`), which the ticket did not list; the hint says `import gokotlin.sync.X`. No ADR: a diagnostic text, no dialect rule changed.
- Findings / open questions added to docs/open-questions.md: none.
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=unresolved_gokotlin_annotation` PASS; `:compiler:driver:test` (`UnresolvedLibraryNameTest` 4 of 4) PASS; full `goldenTest` 373 passed; docs `pnpm run publish` completed (documentation-static updated).
