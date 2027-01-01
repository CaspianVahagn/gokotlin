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
- [x] Each program in a golden, compared with JVM Kotlin, normal and `--prod`, or in the won't-fix list of `CHANGELOG.md`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

- Date: 2027-01-01
- `ArrayDeque.indices` and `lastIndex` in the stdlib. For `d.indices.random()` the default `Random` may stand in a temporary of the type `Random` (`RandomDefaultLowering`), and the size of a deque that nothing reads is no statement (`RangeBoundTemps`).
- `NothingElements`: every other `Iterable<Nothing>` argument or receiver, also of a class of the program, becomes `rt.WidenIterable[T](e)`. It is a view, so only the callee walks it: as often and at the same moment as on the JVM (golden `iterable_nothing_operands` prints each `iterator()` and `hasNext()`).
- `Array.binarySearch` throws a `NullPointerException` where it compares with `null`, the element or the one searched for. It was silently wrong. `List.binarySearch` keeps `null` as the smallest value, as Kotlin does.
- Goldens `deque_indices`, `deque_indices_random`, `iterable_nothing_operands`, `array_binary_search_null`.
- Deviations: the docs site (Definition of Done 5) is left to the coordinator.
- Verification (P-876, P-877 and P-878 together): `compare-jvm.sh`, normal and `--prod`: the JVM output is the `.out` of each new golden. Goldens through the runner: 488 related cases (every one with an own `hashCode`, `getOrPut`, `groupBy`, `toSet`, `toMap`, `put`, `remove`, an `rt.HashMap` in its Go, a `Lazy`, an `ArrayDeque`, `binarySearch`, `Nothing` or an `Iterable`); 20 of them changed on purpose by P-876, all with the same output. The 10 new ones also with `--prod`. `:compiler:backend:test`, `:compiler:driver:test`, `:compiler:frontend-bridge:test`, `:stdlib:checkStdlib`, `launcherCheck`: pass, `gokt/` is unchanged. `rt`: `gofmt`, `go vet`, `go test ./...` clean. Not run: the full `goldenTest` and `goldenProdTest`, `check`, `e2eTest`, `releaseDryRun`.
