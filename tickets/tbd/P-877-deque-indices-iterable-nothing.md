# P-877 · `ArrayDeque.indices`, an `Iterable<Nothing>` as an operand, `Array.binarySearch(null)`

| Field | Value |
|---|---|
| Stage / WP | S9 |
| Depends on | P-870 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
Three rare findings of P-870 (2027-01-01), all older than it.

## Scope
- in: `ArrayDeque<E>.indices` and `lastIndex` do not exist (`Unresolved reference`); Kotlin has both, a deque is a `MutableList` there
- in: **internal error:** `val none: Iterable<Nothing> = listOf(1).mapNotNull { null }; none + 1.0` appends the elements of a `[]struct{}` to a `[]float64`. `NothingElements` has the forms for a list, a set and an `ArrayDeque`; an `Iterable` may be a class of the program, whose `iterator()` may have an effect, so it must be walked once
- in: `arrayOf("a").binarySearch(null)` is `-1`; the JVM throws a `NullPointerException` (the Java function behind it compares with `compareTo`). `listOf("a").binarySearch(null)` is `-1` in both. Fix or won't fix

## Acceptance criteria
- [ ] Each program in a golden, compared with JVM Kotlin, normal and `--prod`, or in the won't-fix list of `CHANGELOG.md`
- [ ] Definition of Done (CLAUDE.md) satisfied
