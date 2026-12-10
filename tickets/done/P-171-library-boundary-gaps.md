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
- [x] test (e2e `library_dependency` style or CliTest) with both cases reports the error at the use's `.kt:line:col`
- [x] `./gradlew build e2eTest` green; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10
- Summary: the IR walk of `TestBoundary` (P-159) is now a shared base `compiler/backend/src/main/kotlin/gokotlin/backend/DeclarationUses.kt` that `LibraryBoundary` and `TestBoundary` both extend; each keeps only its own `use` rule and message. `LibraryBoundary` gains enum entries (`HiddenMode.FAST`, reported at the entry), type arguments in every type it reads (`List<Hidden>`, nested `Map<String, Array<Hidden>>`), type arguments of calls (explicit and inferred), field types, type-parameter bounds, local delegated property and type-alias types, and annotations with their arguments (`@Marker`, `@Uses(Hidden::class)`, `@file:` annotations; the test boundary leaves annotations out, they leave nothing in Go). Fake overrides are skipped (a class that extends a public library class with internal members is no use of them). A constructor call of an internal class is named as the class (`'Marker' is internal`) instead of "the constructor of 'Marker' (a member of the internal 'Marker')". Tests: `DependenciesTest` "an internal enum entry and an internal type used only as a type argument are reported at the use", "internal types are reported in every place a type is named, annotations included", "a class may extend a public class of a dependency that has internal members, they are not used".
- Deviations from ticket/spec: none. Scope note: the brief's extra places (signatures, locals, `is`/`as`, class literals, supertypes, annotation arguments) are all covered.
- Findings / open questions added to docs/open-questions.md: Q516 (a library's `internal typealias` and an `internal const val` folded into an annotation argument are not seen by an IR check; a type is reported at the declaration that writes it, and one use may give two errors).
- Verification: `mise exec -- ./gradlew :cli:test --tests gokotlin.cli.DependenciesTest` green (26 tests); `mise exec -- ./gradlew build` green (396 goldens, launcherCheck OK; a first run had `export_suspend` fail with "done" instead of "cancelled", a timing race in the golden itself, it passed 3/3 alone and in the full rerun); `mise exec -- ./gradlew e2eTest` 23/23; docs site published (`project-layout`, `reference/agents`).
