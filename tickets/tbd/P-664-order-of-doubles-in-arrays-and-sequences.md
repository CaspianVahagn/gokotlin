# P-664 · **Silently wrong.** `sorted()` of an `Array<Double>` or a sequence with NaN, `min()` with NaN or two zeros

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib), 0.21.0-alpha |
| Depends on | P-650 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
The sorting and `min` functions of arrays and sequences order `Double` and `Float` as Kotlin does (NaN is the greatest, -0.0 is less than 0.0), as those of lists already do.

## Evidence
Found by P-650 with a comparison against the JVM, 2026-12-26 (`nan = Float.NaN`). They are intrinsics (`slices.Sort`, `rt.SortedOrdered`) and generic functions that P-650 does not touch.

| Kotlin | JVM | gokotlin |
|---|---|---|
| `listOf(1f, nan, -0f, 2f).toTypedArray().sorted()` | `[-0.0, 1.0, 2.0, NaN]` | `[NaN, -0.0, 1.0, 2.0]` |
| `listOf(1f, nan, -0f, 2f).asSequence().sorted().toList()` | `[-0.0, 1.0, 2.0, NaN]` | `[NaN, -0.0, 1.0, 2.0]` |
| `arrayOf(0.0, -0.0).also { it.sort() }.toList()` | `[-0.0, 0.0]` | `[0.0, -0.0]` |
| `listOf(1f, nan, -0f, 2f).asSequence().min()` | `NaN` | `-0.0` |
| `doubleArrayOf(0.0, -0.0).min()`, `floatArrayOf(0f, -0f).min()` | `-0.0` | `0.0` |

`List.sorted()`, `MutableList.sort()`, `FloatArray.sorted()` and `DoubleArray.sort()` with NaN are right. Not measured: `sortedArray`, `sortDescending`, `max()` of an array with two zeros.

## Acceptance criteria
- [ ] A golden with the output of JVM Kotlin for each row and the functions not measured, `Double` and `Float`, normal and `--prod`
- [ ] No other element type changes its Go
- [ ] Definition of Done (CLAUDE.md) satisfied
