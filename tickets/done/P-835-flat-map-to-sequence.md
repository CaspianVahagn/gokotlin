# P-835 · `flatMap` with a `Sequence` as the result

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.3 |
| Depends on | P-832 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`println(listOf(1, 2).flatMap { sequenceOf(it) })` prints `[1, 2]` as on the JVM. Today: "Cannot infer type for type parameter 'R'" (0.22.0-alpha too).

## Scope
- in: the overloads of `flatMap`, `flatMapTo`, `flatMapIndexed` whose lambda returns the other kind: `Iterable` with a `Sequence`, `Sequence` with an `Iterable`; the ones for arrays and maps as in Kotlin
- in: the inferred type of the calls that compile today stays (P-832: which overloads carry `@OverloadResolutionByLambdaReturnType` decides it)

## Acceptance criteria
- [x] Golden with the output of the JVM, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-832 (2026-12-29), an old gap.

## Completion note
- Date: 2026-12-30
- Cause: the stdlib had no overload whose lambda gives a `Sequence`. New: `flatMap` and `flatMapIndexed` of an `Iterable` and an array, `flatMap` of a map, each with a `Sequence`; `flatMap` of a map with a `Set` or an `Iterable`; `flatMapIndexed` of a `Sequence` (lazy, all four results); `flatMapTo` with all four results, into a `MutableList` or a `MutableSet`, of an `Iterable`, an array, a `Sequence` and a map; of a `String` without the `Sequence`, as in Kotlin.
- Only the overload with the result that Kotlin's own un-annotated function has (`List`; `Sequence` for a `Sequence`) is without `@OverloadResolutionByLambdaReturnType`, so the inferred types of older calls stay, and 9 refused forms give the same messages as before.
- Checked against the JVM: 666 calls (13 receivers, 4 functions with 2 destinations, 15 lambda results; ranges and mixed branches left out, see below), 67 and 43 lines with inference, function references, `return` in the lambda, laziness, evaluation order, wider element types, nullable elements, normal and `--prod`.
- Go: `for inner := range slices.Values([]int{it}) { result = append(result, inner) }` in the loop of `flatMap`; no closure of its own.
- More than Kotlin: an `IntArray` and the other primitive arrays take a `Sequence` too (the array functions are written once for all arrays, ADR-0064).
- Not in this ticket: `flatMapIndexedTo` and `String.flatMapIndexed` do not exist; a lambda that gives a range (`{ 1..it }`) is refused as before.
- Golden: `flat_map_sequence`. No existing golden changed.
- Verification (2026-12-30, final code of the batch): `goldenTest` 1299 passed, 0 failed; `:compiler:backend:test` 60, `:compiler:driver:test` 359 (2 skipped, both benchmarks), `:stdlib:checkStdlib` green; `compareJvm -Pseed=1`: 990 programs compared, 976 the same, 6 refused as documented, 8 with a known difference, 0 new (10 were no valid Kotlin); `goldenProdTest` of the new and changed cases green; `go vet` and `go test` in `rt` green. The gate ran once for P-835, P-836 and P-825 together, not for each commit. The docs site was not changed (the brief leaves it to the coordinator).
