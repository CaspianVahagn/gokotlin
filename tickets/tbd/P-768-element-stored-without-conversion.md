# P-768 · An element that needs a conversion to an `Iterable`, an `Iterator` or a tuple of a type parameter is stored as it is: Go that does not type-check

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | major |
| Spec | docs/spec/03-type-system.md (generics), ADR-0021 |

## Goal
A value that goes into a collection, or that the lambda of an inline function such as `map` returns, is converted to the element type wherever the same value is converted for a variable.

## Evidence
Found by P-766 while the copies that the messages name were run; each is an internal error (`cannot use it (variable of type []int) as rt.Iterable[int] value in argument to append`):

```kotlin
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
class Bag(val xs: List<Sq>) : Iterable<Sq> { override fun iterator(): Iterator<Sq> = xs.iterator() }

fun bags(xs: List<Bag>): List<Iterable<Shape>> = xs.map<Bag, Iterable<Shape>> { it }
fun iterables(xs: List<List<Int>>): List<Iterable<Int>> = xs.map { it.asIterable() }
fun <T : Shape> pairs(xs: List<Pair<T, Int>>): List<Pair<Shape, Int>> = xs.map<Pair<T, Int>, Pair<Shape, Int>> { it }
```

The same with a class that implements `Iterator<Sq>` as an `Iterator<Shape>`. With a local of the target type (`xs.map { val x: Iterable<Shape> = it; x }`) all of them give the result of the JVM.

## Scope
- in: the elements that `intrinsicArg` (`IrToGo.kt`) passes on unconverted: a list as an `Iterable`, a class of the program as an `Iterable` or `Iterator` of other elements, a tuple whose components mention a type parameter
- out: the entry set of a map (P-767)

## Acceptance criteria
- [ ] The functions above give the results of JVM Kotlin, also for `add`, `m[k] = v` and `listOf<Iterable<Shape>>(bag)`; a golden holds them
- [ ] The copy in the messages of `mapText` (`IrToGo.kt`) is the plain `{ it }` again; goldens and dialect text follow
- [ ] Definition of Done (CLAUDE.md) satisfied
