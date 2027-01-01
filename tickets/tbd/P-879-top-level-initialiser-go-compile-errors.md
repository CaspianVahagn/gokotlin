# P-879 · Top-level initialisers that Go rejects

| Field | Value |
|---|---|
| Stage / WP | S9 |
| Depends on | P-875 |
| Route | major |
| Spec | docs/dialect.md (Top-level properties) |

## Goal
A top-level initialiser that Kotlin compiles gives Go that compiles, or a diagnostic.

## Scope
- in: `val x = "abc".substring(5)` at top level: internal error (`invalid argument: index 5 out of bounds`). Go checks a constant index of a constant string in the declaration of a variable; in a function gokt writes the index through a variable already
- in: `val l: Lazy<Int> = lazy { l.value + 1 }` at top level: internal error (`initialization cycle: L refers to itself`). The same for a lambda that calls itself through a function, a legal and useful program: `val f: (Int) -> Int = { if (it == 0) 0 else 1 + again(it - 1) }` with `fun again(n: Int): Int = f(n)`. The value of a variable in such a cycle can be set in a Go `func init()`, which Go's rule does not look into
- out: the order in which top-level properties are initialised (documented, S1-09)

## Acceptance criteria
- [ ] Each program in a golden, compared with JVM Kotlin, normal and `--prod`, or a diagnostic with a way out
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-874 and P-875 (2027-01-01), older than that work.
