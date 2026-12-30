# P-863 · `flatMapIndexedTo`, `String.flatMapIndexed`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.23.0 |
| Depends on | P-835 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
The two missing siblings of `flatMapIndexed` exist.

## Scope
- in: `flatMapIndexedTo` for every receiver that has `flatMapTo`, `String.flatMapIndexed`

## Acceptance criteria
- [ ] golden, compared with the JVM
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-835 (2026-12-30).
