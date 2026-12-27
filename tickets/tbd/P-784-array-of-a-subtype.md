# P-784 · An `Array<Sq>` given as an `Array<out Shape>`: Go that does not type-check

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | ADR-0021 (widening), docs/dialect.md (arrays) |

## Goal
An array that Kotlin takes at a wider element type through `Array<out B>` is right, or a diagnostic at the place that names a way out. Never an internal error.

## Evidence
Found by the probes of P-781; the same without it:

```kotlin
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
fun f(a: Array<out Shape>) = println(a.size)
fun main() {
    f(arrayOf(Sq(3)))                       // cannot use []*Sq{…} as []Shape value in argument to F
    val x = arrayOf(Sq(3)); f(x)            // cannot use x (variable of type []*Sq) as []Shape value
    val y: Array<out Any?> = arrayOf(3)     // []int as []any
}
```

`f(arrayOf<Shape>(Sq(3)))` compiles.

## Scope
- in: an `arrayOf(..)` / `Array(n) { }` written where the wider array is expected is made with that element type; an array that exists is a diagnostic with the copy to write, because a copy does not see a later write to the array; argument, `val`, result, property, element; elements that are a generic class of the program (`Array<Box<Sq>>`, P-781)
- out: the spread `*arr` into a `vararg` (P-224, a copy in Kotlin too)

## Acceptance criteria
- [ ] The literal of the evidence prints what JVM Kotlin prints, normal and `--prod`; the array that exists is a diagnostic with a way out that was run; goldens hold them
- [ ] Definition of Done (CLAUDE.md) satisfied
