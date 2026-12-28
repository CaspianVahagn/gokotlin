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
- [x] The functions of the evidence compile and answer as JVM Kotlin does for a `Cell<Any>(1)`, or are a diagnostic with a way out that was run; goldens hold them
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-28
- Summary: the narrowing forms assert through `any(c)` where Go refuses the assertion on the interface (`IrToGo.fixesArgument`, `assertable`), the way P-386 does for tests that `go vet` rejects: `any(c).(*IntCell)`, `switch t := any(c).(type)`. The answer is that of the JVM; nothing is refused, no scan before the declarations, the Go of other tests is unchanged.
- Deviations: none; ADR-0003 addendum (2026-12-28).
- Findings: P-786 (`class AnyCell(k: String) : Cell<Any>(k)`: the super constructor call has no type argument).
- Goldens: test_for_fixed_argument, test_for_fixed_argument_forms.
- Verification: as in P-784.
