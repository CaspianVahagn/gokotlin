# P-714 · A range of two integer types (`1..n` with `n: Long`) is refused

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (ranges) |

## Goal
`1..n`, `n downTo 1` and `0 until n` with an `Int` and a `Long` compile as in Kotlin.

## Evidence
Found by the review of P-700, 2026-12-27 (probe `/var/tmp/sentinel/p700/mix`):

```kotlin
fun sum(n: Long): Long { var s = 0L; for (i in 1..n) s += i; return s }   // error: Argument type mismatch: actual type is 'Long', but 'Int' was expected.
```

Kotlin has `rangeTo`, `rangeUntil`, `until` and `downTo` for every pair of `Byte`, `Short`, `Int` and `Long` (the result is a `LongRange` when one is a `Long`, else an `IntRange`), and `contains` of another integer type (`i in 1L..n`). `stdlib/src/kotlin/Primitives.kt` has only the pair of the same type; `(b..s)` of a `Byte` and a `Short` is refused too. Arithmetic and comparison of mixed types work.

## Scope
- in: `rangeTo`, `rangeUntil`, `until`, `downTo` and `in` for the pairs that Kotlin has; the loop is the plain Go loop, with a conversion only where a value needs one
- out: unsigned types, which Kotlin does not mix either

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin, normal and `--prod`: loops, `toList()`, `in`, `step`, literal and variable bounds
- [x] The Go of existing loops is unchanged
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: the declarations of Kotlin in `Primitives.kt` / `ranges/Ranges.kt`; `lower/MixedRangeLowering.kt` (before `RangeValueLowering`) makes each a range of one type (`toInt()` / `toLong()`, constants folded), so the range lowerings and `RangeLimits` are unchanged and see them.
- Deviations from ticket/spec: none
- Findings / open questions added to docs/open-questions.md: ticket P-721 (pre-existing vet warning of `r == a..b`).
- Verification: probe against JVM Kotlin, normal and `--prod`; golden `range_mixed_types`; 220 existing goldens with a range unchanged.
