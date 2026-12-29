# P-812 · `IndexedValue(3, "a")` does not compile

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-808 |
| Route | major |
| Spec | docs/dialect.md (`withIndex`) |

## Goal
`IndexedValue(3, "a")` is valid Kotlin: a data class of the stdlib with `index` and `value`. Today: "Too many arguments for 'constructor<out T>(): IndexedValue<T>'".

## Scope
- in: the constructor, `toString`, `equals`, `hashCode`, destructuring, a value that is stored or passed on (`xs.withIndex().toList()`, `first()`)
- in: `withIndex()` in a loop keeps its form without an allocation per element (P-808)
- in: if the costs speak against it, a message with a way out (`Pair`, a data class of the program) instead

## Acceptance criteria
- [ ] Same output as the JVM, normal and `--prod`, or the message
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-806 (2026-12-29).

## Completion note
