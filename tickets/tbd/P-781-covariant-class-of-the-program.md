# P-781 · A `Box<Sq>` given as a `Box<Shape>` of a program's `class Box<out T>`: Go that does not type-check

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | P-778 |
| Route | major |
| Spec | ADR-0003 (generics), ADR-0021 (widening), Q1481 |

## Goal
A value of a generic class or interface of the program that Kotlin takes at a wider (`out`) or narrower (`in`) type argument is right, or a diagnostic at the place that names the way out. Never an internal error.

## Evidence
Found by P-771 (Q1481); the same on `4756df7e`:

```kotlin
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
class Box<out T>(val v: T)
fun take(b: Box<Shape>) = b.v.area()
fun main() {
    println(take(Box(Sq(2))))            // internal error: *Box[*Sq] is no *Box[Shape]
    val b = Box(Sq(3)); val c: Box<Shape> = b; println(take(c))
}
```

## Scope
- in: a constructor call or a generic function call written where the wider type is expected is made at that type (`Box<Shape>(Sq(2))`), as the literals of the stdlib are, where its arguments convert; for a value that exists already, a diagnostic with the way out; use-site variance (`Box<out Shape>`), `in`, sealed hierarchies (`Result`-like `sealed class Res<out T>`), `Nothing` as the argument (`object None : Opt<Nothing>`), nested in lists, tuples and function types
- out: a wrapper or generated interface that would let a value that exists already be used as it is (an ADR of its own)

## Acceptance criteria
- [ ] The first call prints what JVM Kotlin prints, normal and `--prod`; the second is right or a diagnostic that names a way out that was run; goldens hold them
- [ ] No internal error for any place that takes a value (argument, `val`, result, element, property, branch)
- [ ] Definition of Done (CLAUDE.md) satisfied
