# P-856 · `compareTo` of a `Comparable<T>`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.4 |
| Depends on | - |
| Route | major |
| Spec | compiler/backend |

## Goal
`val c: Comparable<Int> = 5; println(c.compareTo(3))` works, also as `c < 3`. Today: `Comparable.compareTo() has no Go mapping`, without a way out.

## Scope
- in: a primitive, a `String`, an enum and a class of the program behind the `Comparable<T>`; `T` a type parameter; `compareValues(a, b)`, `minOf` and `sortedBy` with such values
- out: code that knows the type today stays as it is

## Acceptance criteria
- [ ] golden with the output of JVM Kotlin, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found by the agent of P-828 (2026-12-30); not new in 0.22.3.
