# P-811 · A data class with a `Comparable<Int>` property is refused

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-806 |
| Route | major |
| Spec | docs/dialect.md (data classes) |

## Goal
`data class Cmp(val c: Comparable<Int>)` compiles; `println(Cmp(5))` prints `Cmp(c=5)` as on the JVM.

## Scope
- in: `hashCode`, `equals` and `toString` over a property of type `Comparable<T>`; also nullable, in a value class, and with `T` a type parameter
- in: the message is at `1:1`, the class, and names no way out: ``unsupported: `Comparable.hashCode()` has no Go mapping``. Any case that stays refused is reported at the property
- note: `hashCode()` of a `Comparable<Int>?` variable works already

## Acceptance criteria
- [ ] Same output as the JVM, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-806 (2026-12-29).

## Completion note
