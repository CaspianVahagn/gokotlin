# P-808 · `xs.withIndex().forEach { (i, x) -> }` of a `List`

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-514 |
| Route | major |
| Spec | docs/dialect.md (`withIndex`) |

## Goal
The call compiles to the loop that `for ((i, x) in xs.withIndex())` gives. Today it is refused, and the message names the `for` loop as the way out.

## Scope
- in: `forEach` over `withIndex()` of lists, arrays and other iterables, with `(i, x)`, `(val value, val index)` and `it.index` / `it.value`
- in: say in the ticket which other calls on `withIndex()` (`map`, `filter`, `first`) stay refused, and check that each has a clear message
- out: `IndexedValue` as a value that is stored or passed on

## Deliverables
- `compiler/backend`; goldens

## Acceptance criteria
- [ ] Same output as the JVM, no allocation per element
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by the compiler part of P-514 (2026-12-29); the same with 0.21.0-alpha.

## Completion note
