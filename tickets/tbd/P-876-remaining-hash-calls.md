# P-876 · The rest of the calls of `hashCode` that the JVM does not make

| Field | Value |
|---|---|
| Stage / WP | S9 |
| Depends on | P-869 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
What P-869 left: functions that call `hashCode` of the program more often than JVM Kotlin. Only an effect shows it, no result is wrong.

## Scope
Counts of `hashCode`, gokt / JVM, measured by P-869 (2027-01-01) with keys of an own `hashCode`:
- in: `listOf(a).toSet()`, `toMap()`, `setOfNotNull(a)` and `setOf(*arrayOf(a))` of one element 1 / 0
- in: `put`, `remove` of a map and `getOrPut` where the result is used: one call more (`m.put(a2, 2)` after `mutableMapOf(a to 1)` 3 / 2)
- in: `groupBy` 7 / 6 of four elements
- in: `intersect` 5 / 1, `subtract` 4 / 1, `retainAll` 9 / 3, `removeAll { }` of a set 4 / 3
- in: fewer calls than the JVM: `eachCount` 7 / 9, `map - key` 3 / 5
- out: how often `equals` runs (the JVM's `===` first, its tree bins)

Decide per line whether it is worth it: `rt` and the Go of ordinary programs must not get slower. Won't fix is a valid result, with the line in the CHANGELOG list.

## Acceptance criteria
- [ ] Each line is fixed, with a golden compared with JVM Kotlin (normal and `--prod`), or is in the won't-fix list of `CHANGELOG.md`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- The golden `hash_code_calls` has the cases that are equal.
- `maxBy` / `minBy` of one element are not part of this: by design (P-631, owner).
