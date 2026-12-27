# P-769 · The remaining diagnostics that print `kotlin.…` names, compiler terms or ticket numbers

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | P-766 |
| Route | scout |
| Spec | P-743, P-766 (style of the messages) |

## Goal
Every `unsupported:` message of the compiler names the types as Kotlin source writes them, and says what to write instead where there is something.

## Evidence
P-766 (2026-12-27) corrected the messages for generic arguments and widening. Left: `collections_unsupported`, `linked_map_unsupported`, `nullable_range_unsupported`, and about 20 texts in `IrToGo.kt` (operators such as `operator EQEQ on kotlin.IntArray`, string templates, `===`, `type kotlin.Function0`).

## Scope
- in: message texts only; no program is newly accepted or refused
- in: the messages quoted in `docs/dialect.md`, and a list of old and new texts of those quoted in `../gokotlinDocs`

## Acceptance criteria
- [x] All `unsupported` texts of `compiler/backend` read; every `.err` golden without `kotlin.` names, unless the name is needed to tell two types apart
- [x] Every way out in a changed message was run against the JVM
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: all `unsupported` texts of the backend read. Types are written by `TypeMapper.typeText` (nested classes as `Outer.Inner`, `in` / `out` only where a test or a star projection is named), operators as the source writes them, IR node names became words, ticket / ADR / question numbers are gone (also from the library-header and `LinkedHashMap` messages of driver and frontend-bridge).
- Deviations from ticket/spec: the `@Deprecated` messages of the stdlib still name ADRs (`ADR-0004`, `ADR-0023`, `ADR-0029`): they are stdlib texts, not `unsupported` texts. Internal-error texts ("has no Go name") keep their words.
- Findings: the row `val f = { C.apply { } }` of the site page `reference/not-supported.md` compiles now.
- Verification: diagnostic and warning goldens, `use` goldens, unit tests of backend, driver, frontend-bridge, `checkStdlib`; the ways out compiled and compared with JVM Kotlin, normal and `--prod`.
