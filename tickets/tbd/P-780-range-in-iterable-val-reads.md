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
- [ ] Each line prints what JVM Kotlin prints, normal and `--prod`, or is reported at the read with a way out that was run
- [ ] Definition of Done (CLAUDE.md) satisfied
