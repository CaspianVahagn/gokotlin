# P-778 · A value held at a wider generic type: a nullable `Map.Entry`, the parameter of an inline function, a `var` that Kotlin smart-casts back

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | major |
| Spec | ADR-0021 (widening), P-767 (`entryWiden`) |

## Goal
The value of a variable of the type `B` that was given an `A` is right where the Go types differ, in the three forms below, or a diagnostic.

## Evidence
Found by P-771; the same on `4756df7e`, no inlined call needed.

**1. A nullable `Map.Entry`.** Each function is an internal error (`cannot use rt.Ptr(v) (value of type *rt.Entry[string, int]) as *rt.Entry[string, *int] value in assignment`):

```kotlin
fun a(v: Map.Entry<String, Int>): Int { val q: Map.Entry<String, Int?>? = v; return q?.value ?: 0 }
fun b(v: Map.Entry<String, Int>?): Int { val q: Map.Entry<String, Int?>? = v; return q?.value ?: 0 }
fun c(v: Map.Entry<String, Int>?, w: Map.Entry<String, Int>): Int { val q: Map.Entry<String, Int?> = v ?: w; return q.value ?: 0 }
fun d(v: Map.Entry<String, Int>, b: Boolean): Int { val q: Map.Entry<String, Int?>? = if (b) v else null; return q?.value ?: 0 }
fun main() { val e = mapOf("a" to 1).entries.first(); println(a(e) + b(e) + c(e, e) + d(e, true)) }
```

So is `val e: Map.Entry<String, Shape>? = squares.entries.firstOrNull()`. The non-null forms are right.

**2. A `var` that Kotlin smart-casts to the type of the value it was given.** Compiles and stops at run time with `ClassCastException: rt.SliceIterable[int] cannot be cast to kotlin.collections.Collection`; JVM Kotlin prints 2:

```kotlin
fun c1(v: List<Int>): Int { var q: Iterable<Int> = v; q = v; return q.count() }
fun main() { println(c1(listOf(1, 2))) }
```

With a tuple it is a diagnostic (``unsupported: `smart cast to Pair<String, Int>` of a value of type `Pair<String, Int?>` ``) for `var q: Pair<String, Int?> = v; q = v; q.second`, and an internal error (`invalid operation: _t3 + 1 (mismatched types *int and untyped int)`) for `q = run { val k = v; k }; (q.second ?: 0) + 1`.

**3. The parameter of an inline function.** Internal error (`in call to rt.AnyOrNil, type int of v.Second does not match *T`): the inlined body uses the argument itself, not a value of the type of the parameter:

```kotlin
inline fun useq(q: Pair<String, Int?>): List<Any?> { val r = ArrayList<Any?>(); r.add(q.second); return r }
fun main() { println(useq("a" to 2)) }
```

## Scope
- in: `entryWidens` / `entryWiden` in `IrToGo.kt`, which leave a nullable entry alone: from non-null and nullable to nullable (null stays null), from nullable to non-null behind `?:` and a smart cast; a value, a property, an argument, a result
- in: a smart cast of a local whose Go type is the declared one: read it as the declared type where that is right (`count()` of the `Iterable`), else the narrower value or the diagnostic
- in: the argument of an inlined function whose Go type is not the parameter's: a temporary of the type of the parameter
- out: a `Pair` or `Triple` (`rt.WidenPair` handles null)

## Acceptance criteria
- [ ] The programs above print what JVM Kotlin prints, normal and `--prod`; goldens hold them, with a null entry
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
`rt.Entry` is a struct value, so `*rt.Entry` is only its nullable form: a helper like `rt.WidenPair` (nil gives nil) for the pointer, `rt.Ptr(rt.Widen[..](v))` for a value.
