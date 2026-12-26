# 0064 · One body per collection function, lowered by the static type of the argument

## Status

Accepted (2026-12-25). Implemented: P-497. Amends ADR-0021 (its amendments of 2026-12-25 say what has to work; this one says how).

## Date

2026-12-25

## Context

`map`, `filter`, `max`, `joinToString`, ... were written for `List<T>`, some of them again for `Set`, `Collection`, `Map`, `IntProgression`, `LongProgression`, `CharProgression` and `Iterable`. Most receivers missed most functions: 73 of the 76 probes of P-497 did not compile. Every new function (P-498..P-503) would have to be written up to seven times.

Kotlin writes them once, for `Iterable<T>`. In Go the receivers have nothing in common: a list is a slice, a set and the keys of a map are a Go map, the entries of a map are the map, and a range is no value at all (P-440). An interface over all of them (`rt.Iterable[T]`) would cost an allocation and two dynamic calls per element, and the generated code would show it.

The stdlib is compiled with every program, so the number of its functions is build time (`docs/research/2026-12-compiler-cost-and-bootstrap.md`).

## Options

| | (a) `inline` body over `Iterable<T>`, the loop lowered after inlining | (b) variants per receiver, generated from one source when the stdlib is built |
|---|---|---|
| Functions in the stdlib | one per function, plus the list forms that use an index | up to seven per function |
| Build time | one function more to resolve per new collection function | rises with each receiver and each function |
| Overload resolution | as in Kotlin: one candidate, a user's own extension on `Set<Int>` is more specific and wins | many candidates; `Iterable` and `Collection` values still need a form of their own |
| Compiler work | the receiver takes the type of the argument; the loops exist already | a generator, and a copy of the result in the tree |
| A new receiver (ordered map, P-506) | one case in the loop lowering | all variants once more |
| Go code | the loop a person would write for that type | the same |

A third way, Go generics over `iter.Seq[T]` in `rt`, was not followed: the lambdas would be function values, and a chain would not be readable Go.

## Decision

**(a).** The rules:

1. **One body.** A collection function is an `inline` extension of `Iterable<T>` in `stdlib/src/kotlin/collections/Iterables.kt`. Its body walks `this` with `for` and reads neither an index nor the size.
2. **The argument decides.** After inlining, the variable of a parameter declared `Iterable` (or `Collection`) takes the static type of its argument (`IterableSources.narrowed`, `ReturnableBlocks`). A range, a view of a map (`m.keys`, `m.values`, `m.entries`) and `withIndex()` have no Go value worth making; they go to the place of the parameter, their operands evaluated once, before the body. `ForLoopsLowering` then writes the loop:

   | Static type of the argument | Go |
   |---|---|
   | `List`, `MutableList`, `Collection` (also a type parameter bounded by a list or a set) | `for _, x := range xs` |
   | `Set`, `m.keys` | `for x := range set` |
   | `m.values`, `m.entries` | `for _, v := range m`, `for key, value := range m` |
   | a hashed set or map (ADR-0043) | `for x := range set.All()` |
   | a range or progression | `for x := 1; x <= 5; x++` |
   | `withIndex()` of any of these | the same loop with a counter |
   | `Iterable`, a class of the program | `for it := xs.Iterator(); it.HasNext(); { x := it.Next() }` |

3. **A list keeps a form of its own** where an index, `len` or a call of Go gives better Go: `last()`, `max()`, `sorted()`, `take(n)`, `toList()`, `zip`, `joinToString`. Kotlin picks it because `List` is more specific.
4. **The room for a result** is asked for with the marker `sizeHint(this)`: `len(xs)`, the size of the map behind a view, a count for a range (at most 65536, as a range may be left early). For a source without a known size the reservation is dropped.
5. **An `Iterable` value is made only where the program asks for one** (a parameter of a function that is not inline, a property). A `Set` is then the view `rt.SetIterable(s)` (ADR-0021).
6. **Functions of a range** that need no walk (`first()`, `last()`, `isEmpty()`, `toString()`, `==`, `contains`) are computed from its bounds, before and after inlining (`RangeValueLowering`).
7. **Fusion (ADR-0044)** reads the receiver of a stage from the call, not from the declaration.

## Consequences

- **Build time, measured** (`gokt-jvm build --no-cache`, both compilers with a valid start-up cache, alternating runs, median): `hello` 4.13 s to 4.35 s (+5 %, CPU 38.5 s to 40.1 s), `nats-gokt` 10.16 s to 10.45 s (+3 %, CPU 75.4 s to 79.4 s). The stdlib grew from 2276 to 2360 functions (+850 lines, most of it functions that no receiver but a list had) after the copies per receiver were removed; option (b) would have added a multiple of that. The Go of `nats-gokt` is a little smaller (6717 to 6706 lines without `//line`).
- A new function is written once (P-498..P-503). It works for every receiver, also for the ordered types of ADR-0060: they need a case in `IterableSources` and in the loop lowering, nothing in the stdlib.
- A walk over `m.keys`, `m.values` or `m.entries` no longer copies them first. A lambda that adds or removes keys of `m` while it runs sees Go's rule (an entry that is removed is not visited, an added one may be); on the JVM this is a `ConcurrentModificationException`. `for (k in m.keys)` and `m.forEach { }` have always behaved so.
- The order of a set and of a map is Go's (D14) until P-506; `first()`, `zip`, `joinToString` and `chunked` of one follow it.
- A lambda cannot see which form was taken, but it sees how often it is called and when: `first`, `any`, `take` stop where Kotlin's do. Tests hold that with an iterator that prints.

## Alternatives rejected

- **(b)**: see the table; more functions in every build is what the cost study argues against.
- **`rt.Iterable[T]` for all receivers but lists:** an allocation per call and two dynamic calls per element; unreadable next to a hand-written loop.
- **`slices.Collect(maps.Keys(m))` and the list function:** a copy for each call, and `first()` or `any()` would walk everything.

## Amendment 2026-12-26 (P-503): arrays

`Array<T>`, `IntArray` and the other array classes have the common supertype `ArraySource<out E>`, which Kotlin does not have. A function that reads an array is written once, over `ArraySource<T>.asList()` (the same memory, no copy), instead of once per array class. The supertype has no members and is visible to user code only because the stdlib has no other way to share a receiver; `docs/dialect.md` says not to use it.
