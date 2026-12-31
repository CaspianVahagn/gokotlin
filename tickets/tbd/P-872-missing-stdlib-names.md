# P-872 · Missing in the stdlib: `allDistinct`, `ConcurrentModificationException`, three annotations

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.6 (proposed) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md |

## Goal
Names of Kotlin 2.5 that need no JVM resolve.

## Scope
- in: `allDistinct`, `allDistinctBy` (experimental)
- in: `catch (e: ConcurrentModificationException)`: the class is missing; say in `docs/dialect.md` whether anything throws it
- in: `@ConsistentCopyVisibility`, `@ExposedCopyVisibility`, `@SubclassOptInRequired`

## Acceptance criteria
- [ ] Each program in a golden, compared with JVM Kotlin, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-860 and earlier batches (2026-12-31), older than that work.
