# P-869 · `maxBy` of one element calls the selector, `remove` hashes twice

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.6 (proposed) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md |

## Goal
**Silently wrong only with an effect:** functions call a lambda or `hashCode` of the program as often as JVM Kotlin does.

## Scope
- in: `maxBy`, `minBy`, `maxByOrNull`, `minByOrNull` with one element call the selector, the JVM does not: `listOf(1).maxByOrNull { println("sel $it"); it }`; list, set, array, sequence, map, `Iterable`, `IntArray`; check `maxOf`-like siblings
- in: `remove` of a `mutableSetOf` calls `hashCode` about twice (174 times for 90 elements, the JVM 90); `distinct()` hashes each new element twice
- in: `setOf(x)` and `mapOf(x to 1)` with one element hash it, the JVM does not

## Acceptance criteria
- [ ] Each program in a golden, compared with JVM Kotlin, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-864 and P-860 (2026-12-31), older than that work.
