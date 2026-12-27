# P-779 · `(1..3) as Iterable<Int>` is refused: a range written as the operand of a cast

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | P-776 |
| Route | scout |
| Spec | docs/dialect.md (ranges, casts) |

## Goal
A range written as the operand of a cast to a supertype is the value that a variable of that type gets, or the diagnostic names the way out.

## Evidence
Found by P-776:

```kotlin
fun main() {
    val r = (1..3) as Iterable<Int>
    println(r.count())
}
```

`unsupported: operator kotlin.Int.rangeTo ... this range is used as a value`: the range lowering runs before and does not look through the cast. Not silently wrong.

## Scope
- in: ranges and progressions as the operand of `as` / `as?` to a supertype
- out: other casts of ranges

## Acceptance criteria
- [ ] The program prints what JVM Kotlin prints, normal and `--prod`, or the diagnostic names a way out that was run
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: new lowering `RangeCastLowering` (`lower/RangeValueLowering.kt`, first of the range passes in `Phases.kt`): `as` / `as?` whose operand is a range expression (`Int`, `Long`, `Char`) and whose target is a supertype (`Iterable`, the progression and range classes) is left out, so the range is what a `val` of that type gets. A cast to any other type is reported with a way out that was run. Golden `range_cast`, `range_cast_unsupported`.
- Deviations from ticket/spec (+ ADR link): none. Reads that the declared form `val r: Iterable<Int> = a..b` refuses are refused after the cast too (P-780).
- Findings / open questions added to docs/open-questions.md: none; P-780.
- Verification: probes against JVM Kotlin SAME and SAME-PROD; 142 range and cast golden cases passed, no existing golden changed, plus the 2 new ones; `:compiler:backend:test`, `:compiler:driver:test`.
