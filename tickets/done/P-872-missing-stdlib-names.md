# P-872 · Missing in the stdlib: `allDistinct`, `ConcurrentModificationException`, three annotations

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.6 (proposed) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md |

## Goal
Names of Kotlin 2.5 that need no JVM resolve.

## Scope
- in: `allDistinct`, `allDistinctBy` (experimental)
- in: `catch (e: ConcurrentModificationException)`: the class is missing; say in `docs/dialect.md` whether anything throws it
- in: `@ConsistentCopyVisibility`, `@ExposedCopyVisibility`, `@SubclassOptInRequired`

## Acceptance criteria
- [x] Each program in a golden, compared with JVM Kotlin, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-860 and earlier batches (2026-12-31), older than that work.

## Completion note
- Date: 2027-01-01
- Summary:
  - `allDistinct`, `allDistinctBy` in `IterableSorting.kt`, `SequenceSorting.kt`, `ArraySorting.kt`, with `@ExperimentalStdlibApi`. `hashCode` and the selector run as often as on the JVM. Golden `all_distinct`.
  - `ConcurrentModificationException` in `Exceptions.kt` and `rt/throwable.go`. Nothing in gokt throws it; `docs/dialect.md` says so, also that two goroutines on one map end the program. Golden `concurrent_modification_exception`.
  - The three annotations act in the frontend of Kotlin, which finds them by name: visibility of `copy()`, the opt-in of a subclass, the errors for a wrong place are those of the JVM. So they need no "has no effect" warning as `@JvmInline` does. Goldens `copy_visibility_annotations`, `copy_visibility_annotations_unsupported`, `copy_visibility_annotations_wrong_place_unsupported`.
  - The warning for a data class with a private constructor (P-805) names the two annotations in place of `@Suppress`, which still works (`data_class_copy_warning`).
- Deviations from ticket/spec: a Go sequence makes its second element before `allDistinctBy` calls the selector for the first; the result is the same, the order of effects is not (documented).
- Findings: none beyond P-871.
- Verification: (both tickets) 273 related goldens normal and 273 with `--prod`, 0 failed; 20 new ones among them, the `.out` from the JVM; `:compiler:backend:test` 61, `:compiler:driver:test` 364 (2 skipped), `:compiler:frontend-bridge:test` 104, `:stdlib:checkStdlib`; `rt`: gofmt, vet, tests; `launcherSync` changes nothing. The full suites are the sentinel's.
