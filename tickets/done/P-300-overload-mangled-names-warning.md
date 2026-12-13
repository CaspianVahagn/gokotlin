# P-300 · Warn in a plain build when a library's exported overloads get mangled Go names (GK-110 note, GK-005)

| Field | Value |
|---|---|
| Stage / WP | genki findings (gokotlin-findings.md, re-verified v0.7.1-alpha) |
| Depends on | — |
| Route | scout |
| Spec | plan §3.2 (overload mangling); ADR-0030 (export to Go) |

## Goal
`gokt build` of a library project warns at the declaration when exported overloads get mangled Go names (`Create_String_String_String`), the error `api-dump` / `--export-check` give today.

## Scope
- in: a warning (not an error) with the same text and fix (`name all but one with @GoName`) in the plain build of a project that is a library (has dependents or `export`/`api` config); programs stay silent
- out: changing the mangling

## Acceptance criteria
- [x] golden or e2e warning case; no warning for a program, none after `@GoName`
- [x] `docs/dialect.md`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
GK-110 (positive entry, open note): genki's `Repos.kt:100` `create` overloads were only caught by `api-dump`.

## Completion note
- Date: 2026-12-13
- Summary: `GoNaming` (compiler/backend codegen/GoNames.kt) reports the overload problem of `--export-check` also in a plain build of a library, as a warning with the same text. "Library" is decided in the compiler as: no non-test project file declares a top-level `fun main` (a program has one; dependents or `export` config cannot be seen there, and a program never has a Go consumer). Only exported (`isApi`) overload groups on the surface count, so private/internal overloads stay silent. `--export-check` is unchanged (error). Test: `CliTest` "a plain build of a library warns ... (P-300, GK-110)" covers library warning, `@GoName` on all but one, program, private/internal. `docs/dialect.md` updated.
- Deviations from ticket/spec (+ ADR link): the acceptance asks for "golden or e2e": a CliTest (plain `gokt build` of scratch projects) was used instead because the golden runner compiles programs; no ADR.
- Findings / open questions added to docs/open-questions.md: Q743, Q744
- Verification: see scout report (CliTest, goldens with overloads).
