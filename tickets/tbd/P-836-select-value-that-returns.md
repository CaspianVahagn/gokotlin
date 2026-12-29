# P-836 · A `select` as a value whose cases all return

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.3 |
| Depends on | P-832 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`return select<Int> { onReceive(ch) { return it } }` compiles. Today: "`select` used as a value (it is a statement)". The form without the outer `return` works.

## Scope
- in: a `select` of the type `Nothing` or with cases that never give a value, as the value of a `return`, a `val` and an argument

## Acceptance criteria
- [ ] Golden with the output of the JVM, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-832 (2026-12-29), an old gap.

## Completion note
