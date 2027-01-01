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
- [x] Each program in a golden, compared with JVM Kotlin, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-864 and P-860 (2026-12-31), older than that work.

## Completion note
- Date: 2027-01-01
- Summary:
  - `maxBy`, `minBy` and their `OrNull` forms: not merged. The owner decided on 2026-12-26 that the selector runs for a single element too (P-631, by design); this ticket overlooked it. The owner confirmed it on 2027-01-01. A finished implementation that leaves the Go of ordinary selectors unchanged is on the branch `p869-maxby`.
  - `rt.HashMap` and `rt.HashSet` have no buckets until a key is asked for its hash: `setOf(x)` is `rt.HashSetOfOne`, `mapOf(x to 1)` is `rt.HashMapOfOne`, whose key is only compared. `Remove` asks its own key once; the compaction moves the indices and asks nobody. `Keys()` asks nobody.
  - `distinct()` and `distinctBy { }` of a hashed set are `if seen.Add(x)` instead of `Has` and `Add` (`NewElementLowering`); `if (s.add(k))` and `if (s.remove(k))` of a set of program classes hash once as well.
- Deviations: the `maxBy` line of the scope, see above. Some counts of `hashCode` outside the scope are left (P-876).
- Findings: P-876.
- Verification: golden `hash_code_calls` (37 lines), equal to the JVM in dev and `--prod`; `rt`: `TestHashOfOne`, `TestHashMapRemoveHashesOnce`. Benchmark of `rt` (ABBA, one processor, 60 to 120 runs a side, old/new by minimum): `Get` 0.99, a small set 0.98, put 1000 keys 1.03, add and remove 1000 keys 1.02, add and remove one 1.06, `Keys` 2.97. The other commands are in the note of P-870.
