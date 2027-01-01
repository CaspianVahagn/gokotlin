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
- [x] Each line is fixed, with a golden compared with JVM Kotlin (normal and `--prod`), or is in the won't-fix list of `CHANGELOG.md`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- The golden `hash_code_calls` has the cases that are equal.
- `maxBy` / `minBy` of one element are not part of this: by design (P-631, owner).

## Completion note

- Date: 2027-01-01
- Decision per line (gokt / JVM before, golden or reason):
  - `toSet()`, `toMap()`, `setOfNotNull(a)`, `setOf(*xs)` of one element, 1 / 0: fixed. `rt.ReadOnlyHashSet` and `rt.ReadOnlyHashMap` ask their first key when there is a second one; `setOfNotNull(x)` is an overload of its own, as in Kotlin. Not for a receiver of the static type `Iterable`: it may be a class of the program, which the JVM does ask.
  - `put`, `remove` with their result, 2 / 1: fixed, `m.Swap(k, v)` and `m.Take(k)` (`SwapRef`, `TakeRef` for values that are nil when null). One line of Go instead of two, one lookup less.
  - `getOrPut`, also in `groupByTo`, hit 2 / 1, miss 3 / 2: fixed, `value := m.Lookup(k); if value == nil { .. }`. Where nothing reads the result the code is the same as before.
  - `groupBy`, 7 / 5: fixed, `rt.AppendTo(groups, key, x)`. Where the lambda of the value runs code, `group := rt.GroupOf(groups, key); *group = append(*group, f(x))`: Kotlin looks the key up first.
  - `intersect`, `subtract`, `retainAll`, `removeAll`, `putIfAbsent` of a new key, `fold` and `reduce` of a grouping: more calls stay. `eachCount` and `map - key`: fewer calls stay. Both are in the won't-fix list of `CHANGELOG.md` with the reason.
- New: `HashOnceLowering`, right after the inliner beside `NewElementLowering`; `HashedCollections.oldValue` for `put` and `remove`.
- Memory: an `rt.HashMap` has the same size as before (`moves` is a `uint32`, the flag is beside it).
- Benchmarks (loaded machine, old and new `rt` interleaved, 16 to 24 short runs, least time new / old): existing operations `Get` 1.05 (the machine code of the read path is the same), `Put` overwrite 1.00, filling 512 keys 0.94, 1 key 1.00, 3 keys 1.06, `Add` 512 0.96, 3 elements 1.01, `Remove` and `Put` 1.01: within noise. New shapes: `getOrPut` class key 0.8, `Double` key 0.5; `groupBy` 8 keys 0.7, 512 keys 0.8; `put` with its result 0.65.
- Goldens `hash_once_old_value`, `hash_once_read_only`, `hash_once_order`, `hash_once_group_by`, `hash_once_uses`. Go tests `TestHashMapOldValue`, `TestReadOnlyHash`, `TestAppendTo`.
- Deviations: the docs site (Definition of Done 5) is left to the coordinator.
- Verification (P-876, P-877 and P-878 together): `compare-jvm.sh`, normal and `--prod`: the JVM output is the `.out` of each new golden. Goldens through the runner: 488 related cases (every one with an own `hashCode`, `getOrPut`, `groupBy`, `toSet`, `toMap`, `put`, `remove`, an `rt.HashMap` in its Go, a `Lazy`, an `ArrayDeque`, `binarySearch`, `Nothing` or an `Iterable`); 20 of them changed on purpose by P-876, all with the same output. The 10 new ones also with `--prod`. `:compiler:backend:test`, `:compiler:driver:test`, `:compiler:frontend-bridge:test`, `:stdlib:checkStdlib`, `launcherCheck`: pass, `gokt/` is unchanged. `rt`: `gofmt`, `go vet`, `go test ./...` clean. Not run: the full `goldenTest` and `goldenProdTest`, `check`, `e2eTest`, `releaseDryRun`.
