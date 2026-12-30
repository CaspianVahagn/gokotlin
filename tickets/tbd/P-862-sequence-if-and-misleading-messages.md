# P-862 · `if` with two sequences, and misleading messages of `flatMap` and ranges

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.5 |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md |

## Goal
One internal error goes, and four messages say what is wrong.

## Scope
- in: internal error: `val y = if (n > 0) sequenceOf(null) else sequenceOf(1)`: "cannot use x (variable of interface type any) as *int value" (see also P-857)
- in: `listOf(1, 2).flatMap { it..it + 1 }` is refused with three follow-on messages ("for loop without an iterator", twice "name '<iterator>' is not a valid Go identifier"); if it cannot compile, one message with a way out
- in: `for (i in 1..error("x"))`: "for loop over a range of Int with a bound of another type"
- in: `object O { val q: Int = throw IllegalStateException() }`: `go vet` reports "unreachable code"
- in: an empty `select<Int> { }` gets a message about a `return`

## Acceptance criteria
- [ ] Each program above in a golden, compared with the JVM where it is valid there
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-835 and P-836 (2026-12-30), older than that work.
