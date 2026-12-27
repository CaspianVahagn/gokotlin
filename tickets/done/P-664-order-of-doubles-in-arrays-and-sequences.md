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
- [x] A golden with the output of JVM Kotlin for each row and the functions not measured, `Double` and `Float`, normal and `--prod`
- [x] No other element type changes its Go
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
2026-12-27.

- `Double` and `Float` count as types without a Go order for the intrinsics (`TypeMapper.hasNoGoOrder`), so every sort of an array or a sequence is `rt.Sorted` / `rt.SortInPlace` / `rt.SortDescendingFunc`, as for a list. Those sort floats with `slices.Sort` and put the NaNs and zeros in place after it.
- `min()` / `max()` of an array or list of floats are `rt.MinFloats` / `rt.MaxFloats`; a `Sequence<Double>` and `Sequence<Float>` have their own `min`, `max` and `OrNull` forms.
- `rt.CompareDoubles` and `rt.EqDouble` are small enough for Go to inline (P-650 had made generic loops slower).

With 0.20.0-alpha 48 of the 115 lines of the golden differ from the JVM. No other element type changes its Go. Golden `order_of_doubles_in_arrays_and_sequences` (output of JVM Kotlin), Go test `TestFloatOrder` (every arrangement of up to four special values, long random slices).

Speed, new / 0.20.0-alpha (Go benchmark, ABBA, minimum of the runs):

| | 8 elements | 1000 elements |
|---|---|---|
| `DoubleArray.sort`, `FloatArray.sort` | 0.11, 0.06 | 0.10, 0.07 |
| `DoubleArray.sortDescending`, `List.sorted` | 0.20, 0.18 | 0.10, 0.10 |
| `Array<Double>.sort` | 1.40 (35 to 49 ns) | 0.95 |
| `DoubleArray.min`, `max` | 0.87, 1.21 (8.4 to 10.2 ns) | 0.66, 0.88 |
| `Array<Double>.min`, `List<Double>.min` | 1.03, 1.02 | 0.42, 0.42 |
| `Sequence.max` | 1.04 | 1.00 |
| `sortedBy`, `maxBy` with a `Double` key | 0.39, 0.10 | 0.37, 0.07 |
| inlined `T : Comparable<T>` loop with `>` / `<=` | 1.38 / 1.51 | 1.02 / 2.15 (0.5 to 1.1 ns for each comparison) |

The rows above 1.05 are the price of the right answer for NaN and the zeros: the old code compared with Go's `<`.
