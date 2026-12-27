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
- [ ] All `unsupported` texts of `compiler/backend` read; every `.err` golden without `kotlin.` names, unless the name is needed to tell two types apart
- [ ] Every way out in a changed message was run against the JVM
- [ ] Definition of Done (CLAUDE.md) satisfied
