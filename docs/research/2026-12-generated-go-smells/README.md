# Smells and redundancies in generated Go (2026-12-24, gokotlin 0.18.0-alpha)

Five projects, one analysis each (generated Go read next to its Kotlin source, patterns counted by script, speed claims measured on edited
copies): [gokt-realword](realworld.md), [goktmark](goktmark.md), [nats-gokt](nats.md), [gokt-mqqt](mqtt.md),
[eva-ui-task-manager](eva.md). About 44,300 lines of generated Go. This page merges them; conditions, counterexamples and the emitting compiler
files are in the reports (the compiler files are partly guesses there).

"Measured again" = repeated independently for this page (Go 1.27.5, fastest of 3 runs); the other numbers are from the reports.

## Wrong results

| Finding | Evidence | Ticket |
|---|---|---|
| `getOrPut` tests `containsKey`, Kotlin tests for null: a key with a null value keeps null | reproduced: `mutableMapOf<String, Int?>("a" to null).getOrPut("a") { 1 }` prints `null`, Kotlin `1` | P-467 |
| `coerceIn(min, max)` with `min > max` returns `min`, Kotlin throws `IllegalArgumentException` | reproduced; documented as "not yet, S4" in `docs/dialect.md`, S4 is done | open (owner) |

## A. Speed and allocations

| # | Smell | Where | Gain | Condition that matters | Size |
|---|---|---|---|---|---|
| A1 | `compareBy` / `thenBy` box every key into `any` (`rt.CompareValues`) | 18, all eva | measured again: sort of 200 by two keys 115 -> 24 µs, 3972 -> 1 allocations | typed compare only for a non-null static type; Float / Double need Kotlin's order (NaN greatest, -0.0 < 0.0), not `cmp.Compare` | S |
| A2 | `joinToString` is `result += ...` | all five | measured again: 20 elements 2225 -> 312 ns, 38 -> 1 allocations; quadratic today | `strings.Join` for `List<String>` without a transform, otherwise a `strings.Builder` | S |
| A3 | data class `equals` / `hashCode` through `rt.Equals(any, any)` / `rt.HashCode(any)` | nats 33, eva 33, mqtt 11, goktmark 8 (all uses of the two helpers) | measured again: `List<String>` 515 -> 5 ns, 6 -> 0 allocations. `HashCode` of a `Duration` as an `int64` only 41 -> 31 ns: it needs the typed hash helper, not just a conversion | `slices.Equal` only where Go's `==` is Kotlin's `equals` (not Float / Double, data classes, nullable elements) | M |
| A4 | a value class constructor `t := T(v); return t` keeps `of(..)` just above Go's inlining budget (81 of 80) | mqtt | one allocation less per PUBLISH (4 -> 3, 5 -> 4) | the constructor only stores its field | S |
| A5 | `return rt.Ptr(x)` inside a loop | mqtt | 29 -> 18 ns, 1 -> 0 allocations | - | S |
| A6 | `map.keys.filter { }`, `map.values.sortedBy { }` copy first | eva 3, nats 4 | 31 -> 9 µs (500 keys); 13.7 -> 10.8 µs | the lambda must not change the map | M |
| A7 | sealed hierarchies and base classes keep a `self` field nobody reads | mqtt, nats, goktmark | mqtt 400 -> 368 bytes per message | no member of the base uses `self`; not for open exported classes | M |
| A8 | `val` atomics and mutexes are separate heap objects | nats 29 | subscription 3 -> 1 allocations | initialised fresh, never shared or copied | M |
| A9 | `f!!` of a function value uses reflection (`rt.NotNil`) | goktmark 3 | 8.8 -> 1.4 ns | static type is a function type | S |
| A10 | a constant companion object counts as lazy, so every constructor call runs its guard | eva (105 calls) | 43 -> 38 ns per loop | constructors without effects only | S/M |

Not worth it: `withLock` without its closure (37.3 -> 33.4 ns; without the `defer` a panic leaves the lock held).

## B. Less generated code

| # | Smell | Where | Effect |
|---|---|---|---|
| B1 | verbose `Equals` / `HashCode` / `String` / `Copy` of data classes; 9 of 12 `Copy` in nats' options unused | 60 `Equals`, 62 `HashCode`, 38 `Copy` in total | nats config: 490 of 1236 lines; about -250 (estimate) |
| B2 | an enum's `ValueOf` with one `case` per entry that nothing calls | 22 functions, none called | mqtt codec about -210 lines |
| B3 | an enum argument that names a `const val` becomes `var x = func() int { .. }()` | mqtt 38, 114 lines | constants instead |
| B4 | `selfOrPanic` / `SetXSelf` are emitted although nothing needs them | goktmark, mqtt, nats, eva | goes with A7 |
| B5 | one `init()` per class for `rt.RegisterClassName` | 132 calls | goktmark 42 KB of the binary (0.8 %) |

## C. Readability (the Go compiler produces the same or nearly the same code)

| # | Smell | Where |
|---|---|---|
| C1 | temporaries used once, copies of copies, `_t := f(); if nil { return }; v := _t` | all five; 2051 temporaries in total, not all avoidable (realworld: 91 of 196) |
| C2 | elvis and safe call chains (`?: ""` is 7 lines, `?.x() == true` through a `*bool`) | realworld, eva, mqtt, nats (partly Q604, Q611) |
| C3 | `int(b) == int(int8(int('\n')))` | goktmark, 374 comparisons |
| C4 | smart casts that assert again | goktmark, nats, eva |
| C5 | `transaction { }` with a value, `try` around one Go call: a closure with recover and copied results | realworld 18, eva 8 |
| C6 | an inline argument splits `&&` into `var _t bool` + if / else | goktmark 17, realworld 1 |
| C7 | a receiver `a_` in all 61 methods of a type because one parameter is called `a` | eva |
| C8 | `for i := 0; i < _t; i++` with a hoisted bound instead of `for i := range n` | goktmark 34 |

## Fine

Goroutines, channels, `select`, `group`, `use`; `when` over sealed types; default arguments (no bridges); map chains with capacity; no unused
top-level functions; encoder and hot parser paths at parity with hand-written Go.

## Not checked

Load tests with the changes applied, whole-program gains of A3, A5, A6, A8 and A10, and the exact compiler site of several findings.
