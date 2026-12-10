# P-171 · Library boundary check misses `internal` enum entries and type arguments

| Field | Value |
|---|---|
| Stage / WP | P-145 follow-up, found while doing P-159 (2026-12-10) |
| Depends on | — |
| Route | major (owner 2026-12-10: compiler / runtime work goes to the major) |
| Spec | ADR-0045; `docs/dialect.md` "Dependencies on other gokotlin projects" boundary rules; `compiler/backend/src/main/kotlin/gokotlin/backend/TestBoundary.kt` (P-159, covers both cases for its own check) |

## Goal
A project that uses an `internal` declaration of a gokotlin library through an enum entry (`HiddenMode.FAST`) or only as a type argument (`List<Hidden>`) gets the P-145 boundary error, like the other reference kinds.

## Scope
- in: `LibraryBoundary` gets `visitGetEnumValue` and type-argument / declared-type scanning (copy from `TestBoundary`); consider sharing a small visitor base between the two if it stays readable.

## Acceptance criteria
- [ ] test (e2e `library_dependency` style or CliTest) with both cases reports the error at the use's `.kt:line:col`
- [ ] `./gradlew build e2eTest` green; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
