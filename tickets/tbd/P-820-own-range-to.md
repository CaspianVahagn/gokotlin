# P-820 · `for (i in a..b)` with an own `rangeTo` that returns `IntRange`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.x |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (ranges) |

## Goal
`operator fun Day.rangeTo(o: Day): IntRange` is usable in a `for`: today it is refused with a message about `for` loops.

## Acceptance criteria
- [ ] `for (i in a..b)` with such an operator runs as on the JVM (golden), or the message names the way out: `val r = a..b; for (i in r)`, if that works
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-810 with a contextual operator; it has nothing to do with contexts.

## Completion note
