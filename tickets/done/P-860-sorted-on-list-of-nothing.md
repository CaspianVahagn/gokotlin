# P-860 · `sorted()` on a list of `Nothing`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.x |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md |

## Goal
`sorted()` and its siblings resolve for a `List<Nothing>`.

## Scope
- in: the program below and its sibling forms, compared with JVM Kotlin
- in: every function of our stdlib with extra overloads for `Double` and `Float` (`max`, `min`, `sortedDescending`, ..)

```kotlin
println(listOf(1, 2).mapNotNull { null }.sorted())
```

Now refused: "Overload resolution ambiguity", probably from the extra overloads for `Double` and `Float`.

## Acceptance criteria
- [x] The program and its sibling forms give the output of JVM Kotlin, in normal and `--prod` builds; golden `sorted_of_nothing`
- [x] A form that stays unsupported is a diagnostic with a way out
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-849 (2026-12-30), older than that work. Not silently wrong: the build stops.

## Completion note

- Date: 2026-12-31
- **Summary.** A `List<Nothing>` is a `List<Double>` and a `List<Float>` at once, so two overloads fitted equally well. `sorted()` and `sortedDescending()` of a `List`, `Collection`, `Set` and `Iterable` and `binarySearch` of a `List`, `allEqual` of an `Iterable` and a `Sequence` have an overload for `Nothing`, the most specific one. The `Double` and `Float` functions are untouched. `sort()` of a `MutableList<Nothing>` reached through `apply` was an internal error (`struct{} does not satisfy cmp.Ordered`): `Nothing` has no Go order now (`TypeMapper.hasNoGoOrder`).
- The family was compared with JVM Kotlin by 957 generated calls (54 functions on 11 receivers of `Nothing`, 33 more on 11 receivers with and without elements) and 110 of `allEqual` and `isSorted` with the opt-in. `max`, `min`, `maxOrNull`, `minOrNull`, `sum` and `average` of `Nothing` are ambiguous in Kotlin itself, too.
- **Stays refused:** `sortedBy`, `sortedByDescending`, `sortBy`, `sortByDescending` with a selector that never returns (`{ it }` on a `List<Nothing>`, `{ TODO() }` on any list). Way out, checked on both sides: `sortedBy<Nothing, Int> { it }`. An overload for a selector of `Nothing` was tried and removed: it is the most specific one for every lambda and broke `sortedBy { 1 }`.
- Golden: `sorted_of_nothing` (`.out` from JVM Kotlin 2.5.0). Changed goldens: none.
- Findings (older, reported): `maxBy` and its siblings call the selector for a single element; `allDistinct` and `allDistinctBy` of Kotlin 2.5 are missing; three internal errors of other calls.
- Verification: `:compiler:backend:test` 60, `:compiler:driver:test` 361 (2 skipped), `:compiler:frontend-bridge:test` 104, 0 failed; `checkStdlib`, `checkStdlibExt`, `launcherCheck` ok; one `goldenTest` for P-868, P-860 and P-858 together: 1325 passed, 1 failed (`sorted_of_nothing`, extended during the run, passes on its own since), 0 skipped; the golden is the same as JVM Kotlin, normal and `--prod`.
