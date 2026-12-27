# P-785 · `c is IntCell` of a `Cell<Any>`: "impossible type assertion"

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | P-781 |
| Route | scout |
| Spec | ADR-0003 (generics, addendum P-781) |

## Goal
A test or cast for a class that fixes the type argument of its supertype is right, or a diagnostic that names a way out. Never an internal error.

## Evidence
Found by the probes of P-781; the same without it:

```kotlin
open class Cell<out T>(val v: T)
class IntCell(val n: Int) : Cell<Int>(n)
interface Src<out T> { fun next(): T }
class A(val n: Int) : Src<Int> { override fun next() = n }
fun k(c: Cell<Any>): Int { if (c !is IntCell) return -1; return c.n }   // impossible type assertion: c.(*IntCell) ... have V() int, want V() any
fun j2(c: Src<Any>): Int = (c as A).n + c.n                              // the same
```

The same for `this is Err` in a `sealed class Res<out T> { abstract fun get(): T }` with `class Err : Res<Nothing>`.

## Notes
- `println(c is IntCell)` and `c as? IntCell` compile and are right (`rt.Is`, `rt.AsOrNil`): only the narrowing forms (the type assertion, the type switch, the smart cast) fail. A diagnostic for every such test refuses programs that work; tried in P-781 and taken back.
- Since P-781 no `IntCell` can be behind a `Cell<Any>`, so `false` is the right answer of the test.
- A scan before the declarations are generated registers the imports in another order and changes the aliases of a file (`ast` / `ast2` in goktmark).
- Way out that was run (golden covariant_class_way_out): a type parameter, `class None<T> : Opt<T>`, `class CountCell<T>(val n: Int, v: T) : Cell<T>(v)`.

## Acceptance criteria
- [ ] The functions of the evidence compile and answer as JVM Kotlin does for a `Cell<Any>(1)`, or are a diagnostic with a way out that was run; goldens hold them
- [ ] Definition of Done (CLAUDE.md) satisfied
