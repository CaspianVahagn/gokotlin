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
