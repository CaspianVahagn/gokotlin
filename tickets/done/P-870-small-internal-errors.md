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
- [x] Each program in a golden, compared with JVM Kotlin, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-860 (2026-12-31), older than that work.

## Completion note
- Date: 2027-01-01
- Summary:
  - A function argument of any stdlib function with a Go template is converted to the function type of the call (P-859 did it for `lazy`), but not where the function has a form of its own for `Unit` (`unitTarget`: `runBlocking`, `async`). Not only `sortedBy`: `map`, `filter`, `zip`, `onEach`, `runningFold`, ... of a sequence had the same error.
  - `binarySearch(null)`: `ArrayVariables` reads an element of a retyped `MutableList`, the `result` of an inlined `filter { }`, with its own type, so that it is boxed for the comparison.
  - `val b = null` as an operand or argument: an inlined parameter keeps its declared type (`var element *string = nil`, `ReturnableBlocks.narrowedElsewhere`); where the null goes into a list, set, map or `==` directly it is `nil`.
  - An `ArrayDeque<Nothing>` becomes an empty list of the other element type (`NothingElements`, `emptyDequeAs`).
  - `error class E`: the two follow-up errors of Kotlin are dropped (`MissingFeatures.consequences`). A type and the call that makes it, refused for one reason on one line, is one error (`GoktDiagnostics.report`).
  - `ArrayDeque.asReversed()` is an error that names `reversed()` and a loop over the indices, as for a `MutableList` (Q646, owner 2026-12-28): a live view does not exist.
- Deviations: `asReversed()` is not a program that compiles but a diagnostic, by the decision for `MutableList`.
- Findings: P-877 (`ArrayDeque.indices`, `Iterable<Nothing> + x`, `arrayOf("a").binarySearch(null)`).
- Verification: goldens `seq_wider_selector`, `binary_search_null`, `null_variable_operands`, `nothing_deque_operands` (equal to the JVM in dev and `--prod`), `nothing_map_keys_unsupported`, `deque_as_reversed_unsupported`, `missing_features_unsupported` (two lines fewer). For both tickets: 154 related goldens in dev (4 failed on the `Unit` block of `runBlocking`; fixed, and green in the next run), then 196 with sequences and coroutines, all green; 39 new and changed ones with `--prod`, green. Unit tests: backend 60, driver 363, frontend-bridge 104, 0 failed; `checkStdlib`, `go vet` and `go test` of `rt` green. `launcherSync` changes nothing. The full suites are left to the gate of the batch.
