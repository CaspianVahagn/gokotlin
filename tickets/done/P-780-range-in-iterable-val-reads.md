# P-780 · A range declared as `Iterable<Int>` refuses reads that a range `val` has

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | P-779 |
| Route | scout |
| Spec | docs/dialect.md (ranges) |

## Goal
A local `val` of a range declared (or cast to) a supertype is read in every way that JVM Kotlin allows and a range `val` supports, or each refusal names a way out.

## Evidence
Found by P-779 (each run alone; all are valid Kotlin and refused, none is silently wrong):

```kotlin
fun main() {
    val r: Iterable<Int> = 1..3
    for (i in r) print(i)                                   // refused
    println("$r")                                           // refused (`println(r)` works)
    println(r == r)                                         // refused
    for ((i, v) in r.withIndex()) print("$i$v ")            // refused
    val n: Iterable<Int>? = 1..3
    println(n?.count())                                     // refused, also `n!!.count()` and `if (n != null) n.count()`
    val a: Iterable<Any> = 1..3
    println(a.joinToString())                               // "for loop over a range of Any with a bound of another type"
    println((1..3)?.count())                                // "for loop over IntRange: a range that is a parameter, ..."
}
```

The message of most of them is "operator `rangeTo` is not supported ... this range is used as a value", at the `val`, not at the read.

## Scope
- in: the reads above, or a message at the read that names a way out which was run
- out: passing a range to a function that is not inline

## Acceptance criteria
- [x] Each line prints what JVM Kotlin prints, normal and `--prod`, or is reported at the read with a way out that was run
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `RangeCastLowering` (`lower/RangeValueLowering.kt`) gives a local `val` of a range expression declared as `Iterable` of its element type, or as a range class, the class of the range (and drops the implicit cast of `r.toString()`), so it is read as `val r = a..b`. `for` over `Iterable.iterator()` of a range is recognised; `withIndex()` of a range `val` is a supported read (was refused for `val r = a..b` too). A `val` declared nullable or with a wider element type, and `?.` on a range, are reported at the read with a way out (`RangeValueLowering.reportWidened`); the `for loop over a range of Any` message names `(a..b).toList()`. Goldens `range_iterable`, `range_iterable_unsupported`, `range_iterable_any_unsupported`.
- Deviations from ticket/spec (+ ADR link): none.
- Findings / open questions added to docs/open-questions.md: none.
- Verification: probes and `range_iterable` against JVM Kotlin SAME and SAME-PROD; 246 range golden cases (243 existing ones unchanged), the 3 new ones re-run after their last edit; `:compiler:backend:test` (53), `:compiler:driver:test` (343, 2 skipped). Docs site text is in the hand-off; the site is not edited.
