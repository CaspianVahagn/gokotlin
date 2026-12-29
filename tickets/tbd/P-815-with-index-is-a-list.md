# P-815 · `withIndex()` of a list is a list, not a lazy `Iterable`

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-812, P-814 |
| Route | major |
| Spec | docs/dialect.md (`withIndex`), ADR-0064 |

## Goal
Decide per difference: follow the JVM, or document it.

## Scope
- `val ml = mutableListOf(1, 2, 3); println(ml.withIndex().map { (i, x) -> if (i < 2) ml[i + 1] = 50; x })` prints `[1, 2, 3]`; the JVM prints `[1, 50, 50]`
- `xs.withIndex() == xs.withIndex()` is true; false on the JVM
- `withIndex().last { }` runs its predicate from the back
- `==` of two `IndexedValue`s is refused without a way out
- `for ((i, c) in "xy".withIndex())` walks an iterator, the `forEach` form is a plain `range`

## Acceptance criteria
- [ ] Each point is fixed (compared with the JVM) or in `docs/dialect.md` and the CHANGELOG
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-808 (2026-12-29); the same with 0.21.0-alpha.

## Completion note
