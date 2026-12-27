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
- [x] The programs above print what JVM Kotlin prints, normal and `--prod`; goldens hold them, with a null entry
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
`rt.Entry` is a struct value, so `*rt.Entry` is only its nullable form: a helper like `rt.WidenPair` (nil gives nil) for the pointer, `rt.Ptr(rt.Widen[..](v))` for a value.

## Completion note
- Date: 2026-12-27
- Summary:
  1. **Nullable entries**: `entryWidens` holds for each combination of a nullable and a non-null entry, `rt.Widen` makes the box of an entry of other type arguments (`rt.Widen[*rt.Entry[K, V]](e)`, nil for null), also in a list and in a tuple.
  2. **Smart-cast `var`**: `lower/SmartCastReads.kt`, before the inliners, reads the variable as it is declared: a member through the declared type and its result narrowed (`*q.Second`, `xs[0].(*Sq)`), the variable itself where its own type is expected, a `Pair`, `Triple` or entry made again for the narrower type, a temporary of `?.` or of a destructuring as the variable. A list is copied to the narrower elements (`rt.WidenList[*Sq](q)`), also for `for` and the inlined functions, which were Go that does not type-check for a member of the narrower class (`q.sumOf { it.side }`). An `Iterable` that holds a list is that list for `rt.AsList` (`x as List<Int>` too).
  3. **Inline parameter**: a parameter that is a tuple, an entry or a function value of another Go type than its argument stays a variable of its own type when the body reads a part that differs (`ReturnableBlocks.otherComponents`).
- Diagnostics: a list of boxes read as `List<Int>`, an `Iterable` or a `Sequence` of other elements, a function value and a `Comparator` where the whole narrower value is needed. The text names the declaration that reads the variable as declared; each form was run. Golden `smart_cast_var_unsupported`.
- Goldens: `nullable_map_entry_widened`, `smart_cast_var_wider_type`, `inline_parameter_wider_type`, `smart_cast_var_unsupported`.
- Deviations from ticket/spec (+ ADR link): none; function values, sequences and comparators had the same internal error as the tuples and are right or a diagnostic now. [ADR-0021](../../docs/adr/0021-generics-representation-p17.md), amendment.
- Findings / open questions added to docs/open-questions.md: Q1487
- Verification: the programs of the ticket and five probe programs (nullable entries in properties, results, lists, tuples, function types and branches; inline functions in inline functions; the ways out of the diagnostics) and 1236 generated functions that read a smart-cast `var` (21 pairs of a declared and a given type) against JVM Kotlin, normal and `--prod`, without a difference and without an internal error; what does not compile is a diagnostic. `rt`: gofmt, vet, tests (`TestWidenEntries`, `TestAsList`). Goldens, unit tests and what was not run: as for P-777.
