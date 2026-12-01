# S3-23 · Generic user code over the standard library's inline functions (S3-13 follow-up)

| Field | Value |
|---|---|
| Stage / WP | S3-23 (follow-up) |
| Depends on | S3-13, S2-03 |
| Route | scout |
| Spec | docs/adr/0003-generics.md, docs/open-questions.md (Q66, Q60, Q99, Q71) |

## Goal
Let a generic user function call the stdlib's collection functions on its own type parameter: `fun <T, R> mapIt(xs: List<T>, f: (T) -> R) = xs.map(f)`, `xs.filter`, `xs.lastOrNull()`, `xs.sorted()` for `T : Comparable<T>`.

## Scope
- in: the stdlib `inline` functions that declare `reified` type parameters only because the inliner lost the Go type of a local (Q66) are declared without `reified` again, where the inlined IR now keeps `T`; the frontend error "Cannot use 'T' as reified type parameter" goes away; the `orderedGreater` / `orderedLess` intrinsics of `sortedBy` (Q71) become `rt.Compare`; the `element!!` workaround of Q99.
- out: new stdlib functions.

## Deliverables
- `stdlib/src/kotlin/collections/*.kt` – the `reified` markers that are no longer needed
- `tests/golden/generics_stdlib.kt` + `.out` + `.go` (new)

## Acceptance criteria
- [x] `mapIt`, `keep`, `lastOrNullOf` and `sortedCopy` of a generic `T` compile and print the Kotlin result (golden `generics_stdlib`)
- [x] `./gradlew check :stdlib:checkStdlib` green; no existing golden changes except where a `rt.Compare` replaces an intrinsic; Definition of Done (CLAUDE.md) satisfied

## Notes
S3-13 measured it: a user generic function that calls `xs.map { }` fails in the frontend with "Cannot use 'T' as reified type parameter".

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: why `reified` was needed (Q66, Q129): the Kotlin inliner substitutes the call's type arguments into the inlined body only for a `reified` type parameter and the upper bound (`Any?`) for any other. `InlinePhase.MarkReified` now marks every type parameter of an `inline` function reified in the IR before inlining (the frontend has already run, nothing is checked at run time), so the inlined `val result = mutableListOf<R>()` keeps `R`, also when `R` is a type parameter of a generic user function; the stdlib functions in `collections/*.kt` and `Tuples.kt` are plain again (71 markers removed), and the frontend error "Cannot use 'T' as reified type parameter" is gone. The `orderedGreater` / `orderedLess` intrinsics are deleted: the loops of `min` / `max` / `sortedBy` ... write `a > b`, which is the Go operator for a primitive (`IrToGo.isPrimitiveComparableCompare`, the inliner has substituted `Int`) and `rt.Compare` for a `T : Comparable<T>`. `sorted()` got a second template (`@GoIntrinsic unorderedTarget`, new `rt.Sorted`) for a type parameter or a class element, since `slices.Sorted` needs `cmp.Ordered`. `exprAs` strips the inliner's `IMPLICIT_CAST` around an inlined `return null` (`rt.Zero[T]()` for a `T?`). Golden `generics_stdlib`: `mapIt`, `keep`, `lastOrNullOf`, `sortedCopy` plus `max`, `minOrNull`, `sortedBy`, `fold`, `firstOrNull`, `all`, `zip`, `drop`, `filterNotNull`, `flatten`, `reversed`, `plus`, `buildList` and a user `inline fun <T>` over a generic `T`, with an `Int`, `String` and a `Comparable` class.
- Deviations from ticket/spec (+ ADR link): the `element!!` of Q99 stays (Q130): it is the unboxing of `*int` into `int`, not a dead check; removing it makes `go vet` fail (`append([]int, *int)`). ADR-0003 text about `reified` updated; the scheme is unchanged.
- Findings / open questions added to docs/open-questions.md: Q66, Q71, Q114 resolved, Q60 resolved for type arguments; Q129 (the mechanism), Q130 (`!!`), Q131 (`sorted()` / compare forms).
- Verification: `./gradlew goldenTest` 107 passed, 0 failed with no existing golden `.go` changed (the ordered intrinsics were replaced by the same `a > b`); `./gradlew check :stdlib:checkStdlib` BUILD SUCCESSFUL; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` clean (new `TestSorted`).
