# P-873 · `-` and `+` of a sequence, list or set and a whole collection

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.5 |
| Depends on | P-857 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
Each `plus` and `minus` of JVM Kotlin has its overload, with the same result.

## Scope
- in: `sequenceOf(1, 2, 3) - listOf(1, 2)` gives `[1, 2, 3]`; the same with a set, a sequence, an `Iterable`; `- arrayOf(3)` is refused with a confusing `==` message
- in: `listOf(1, 2) + sequenceOf(3)` prints a function address; `listOf(1, 2, 3) - sequenceOf(3)` removes nothing; the same for a set
- in: compare the whole family with JVM Kotlin: receiver List, MutableList, Set, Iterable, Sequence, Map, array; right side element, List, Set, Iterable, Sequence, Array, Pair; also `+=` / `-=`, `addAll` / `removeAll` / `retainAll`
- in: any overload that is still missing is refused, never taken as an element

## Acceptance criteria
- [ ] Each program in a golden, compared with JVM Kotlin, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-857, P-862 and P-859 (2026-12-31), older than that work.
