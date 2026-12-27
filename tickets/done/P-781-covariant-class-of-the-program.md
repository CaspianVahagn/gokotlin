# P-781 · A `Box<Sq>` given as a `Box<Shape>` of a program's `class Box<out T>`: Go that does not type-check

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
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
- [x] The first call prints what JVM Kotlin prints, normal and `--prod`; the second is right or a diagnostic that names a way out that was run; goldens hold them
- [x] No internal error for any place that takes a value (argument, `val`, result, element, property, branch)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: every value of the static type `Box<Shape>` is a Go `*Box[Shape]`. A constructor or generic function call at a place that expects a wider type argument gets the arguments of that place (new lowering `WiderClassArguments`, before the inliners; both calls of the evidence through `take(Box(Sq(2)))` = `Take(NewBox[Shape](NewSq(2)))`). An object that exists is a diagnostic with a way out (`IrToGo.classProblem`, `codegen/WidenedClasses.kt`), in lists, maps, sets, tuples, `Result`, sequences and function types too. An interface or open class whose Go interface does not name `T` takes an existing object as before, but not where the program (or a library's unseen file) tests for a subclass with the argument.
- Found on the way, also fixed: `r is Ok` was false for a `Res<Shape>` made as `Ok(Sq(2))` (**silently wrong**); `val ys: List<Box<Shape>> = xs` and the same with a `Pair` panicked at run time; the smart cast after `b = Box(Sq(3))` works for what is read from it; `==` / `===` of two instantiations compile (`rt.Equals`, `rt.Same`); the type arguments of `show(r)` are written where Go cannot infer them from an interface without `T`.
- Deviations: none from the scope. [ADR-0003](../../docs/adr/0003-generics.md), addendum P-781. The Go of a right program changes in one case: `val r: Res<Shape> = Ok(Sq(2))` in a program without a test for `Ok` is `NewOk[Shape](..)`, was `NewOk(..)`. None of the 306 goldens that were run and none of the ten sample projects has it.
- Known limits: the unchecked downcast `x as Box<Sq>` / `r as Ok<Sq>` of a `Box<Shape>` / `Res<Shape>` is a diagnostic (cast what is read from it, `x.v as Sq`); it worked before where the object was made as `Box(Sq(2))`. With a type parameter in the types it stays the run-time cast. `b.items.map { .. }`, `b.let { .. }`, `b.copy(..)` after such an assignment are a diagnostic, as before.
- Findings: P-784 (`Array<Sq>` as `Array<out Shape>`, also of `Array<Box<Sq>>`: still an internal error, as without this change), P-785 (`if (c !is IntCell) return` of a `Cell<Any>`). Q1481 closed.
- Verification: about 200 small programs (each place that takes a value, sealed hierarchies, `in`, smart casts, casts, equality) against JVM Kotlin: the same output or a diagnostic, except arrays (P-784), narrowing tests for a class with a fixed argument (P-785), a cast from `Any` to `Box<Shape>` of a `Box<Sq>` (stricter than on the JVM, ADR-0003) and a list that is a snapshot of a `MutableList` (documented). The goldens `covariant_class_values`, `covariant_class_smart_casts` and `covariant_class_way_out` also with `--prod`. 306 affected goldens passed, none with changed Go; unit tests of backend (53), driver (343, 2 skipped) and frontend-bridge (74) without a failure; `:stdlib:checkStdlib` and `launcherSync` without a change; the Go of ten sample projects generated from nothing is byte for byte the same as before and compiles. Not run: the full golden, e2e, plugin and release suites.
