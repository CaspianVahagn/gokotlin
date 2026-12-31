# P-870 · Three internal errors: `sortedBy` with a wider selector, `binarySearch(null)`, `ArrayDeque<Nothing>.plus`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.6 (proposed) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md |

## Goal
Three programs that are valid in Kotlin compile.

## Scope
- in: `sequenceOf(3, 1).sortedBy(fun(x: Any?) = x.toString()).toList()`: the selector does not fit `rt.SeqSortedBy`
- in: `listOf(1).filter { false }.binarySearch(null)`: internal error in `rt.ComparePtrs`
- in: `ArrayDeque<Nothing>().plus(1.0)`
- in: `error class E` gives two follow-up errors, a map of `Nothing` is reported twice
- in: `val b = null; println(listOf<String?>("a") + b)`: internal error; the same with `-`, `+=` and `-=` (P-873)
- in: `ArrayDeque.asReversed()` does not exist (P-873)

## Acceptance criteria
- [ ] Each program in a golden, compared with JVM Kotlin, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-860 (2026-12-31), older than that work.
