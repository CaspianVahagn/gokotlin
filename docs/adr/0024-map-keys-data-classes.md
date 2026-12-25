# 0024 · Map and set keys: data classes as key structs, plain classes by identity

## Status

Accepted (P-18, Q11, Q67, Q73). Amended 2026-12-08: the keys reported below (lists, custom `equals`, data classes with a List / Double / nullable field, open classes, `Double`, `Pair` with any component) are stored in `rt.HashMap` / `rt.HashSet` since P-25, [ADR-0043](0043-hash-bucket-map.md); only nullable, array and `Set` / `Map` / `MutableList` keys are still reported. Amended 2026-12-25 (P-540): a defined Go integer, string or bool of a binding (`time.Month`) is a key itself (`map[time.Month]string`), also as a field of a key struct. Not a key: a defined Go float (NaN, `-0.0`), a type with an `Equals` method of its own, a Go struct (held as a pointer), interface, map, slice or func.

## Date

2026-12-03

## Context

`Map<K, V>` is `map[K]V` and `Set<T>` is `map[T]struct{}` (D14, ADR-0004). A Go map compares its keys with `==`. That is Kotlin's `equals` for the primitives, `String`, enums and value classes (a named Go type), and it is wrong for a class: a class is a pointer (`*Point`), so two equal data class instances are two keys. Until P-18 every class-typed key was reported (Q11).

Programs key maps by a data class all the time (`Map<Point, Cell>`, `groupBy { it.position }`, `Set<Coord>` for visited cells). Owner decision (2026-12-03): **a value key only** ("option (a)"). A data class whose fields are all comparable is a Go value key; every other class-typed key keeps a clear diagnostic. The hash-bucket map (`rt.HashMap`, `hashCode` / `equals`) is not part of P-18; it is P-25, for concrete code only.

## Decision

**A data class that is a key of a `Map` / `MutableMap` / `Set` / `MutableSet` is stored as its key struct.** For `data class Point(val x: Int, val y: Int)` that is used as a key anywhere in the program, the compiler writes next to the class:

```go
type PointKey struct {
	X int
	Y int
}
func (p *Point) AsKey() PointKey   { return PointKey{X: p.X, Y: p.Y} }
func (k PointKey) AsValue() *Point { return NewPoint(k.X, k.Y) }
func (k PointKey) String() string  { return k.AsValue().String() }
func (k PointKey) HashCode() int   { return k.AsValue().HashCode() }
```

and a `Map<Point, V>` is `map[PointKey]V`, a `Set<Point>` `map[PointKey]struct{}`. The struct holds the fields of the primary constructor, which are the fields of the generated `equals`, so Go's `==` of two key structs is the data class's `equals`. A nested data class field is its own key struct (`CellKey{At PointKey, ...}`, recursively).

**Where the conversion happens (`IrToGo`, `codegen/MapKeys.kt`):**

| Kotlin | Go |
|---|---|
| `m[p]`, `m[p] = v`, `put`, `remove`, `containsKey`, `getOrDefault`, `getValue`, `p in s`, `s.add(p)`, `s.remove(p)` | the key argument is `p.AsKey()` (a key operation: the `$1` of the intrinsic template) |
| `setOf(p, q)`, `mutableSetOf(...)`, `mapOf(p to 1)`, `mutableMapOf(...)` | every element / key of the literal is `p.AsKey()` |
| `for (k in s)`, `for ((k, v) in m)`, `for (k in m.keys)` (and everything that is a loop after inlining: `toList`, `filter`, `map`, `forEach`, `any`, `count`, ...) | the first statement of the body is `k := k.AsValue()` |
| `m.entries` | `rt.EntriesBy(m, PointKey.AsValue)` (the entries hold the instances) |
| `m.keys`, `m.values`, `size`, `isEmpty`, `clear`, `==`, printing | unchanged: `keys` is the same Go set type, `rt.ToString` calls the `String()` of the key struct, `rt.Equals` compares the key structs |

A key read back is a **new instance** made by the constructor: `===` of it with the instance that was put in is false (equality, `hashCode` and `toString` are the same). For that reason a data class is a key only if the constructor can make it again: no `init` block, no property with a backing field that is not a primary constructor property (equals ignores such state; the instance read back would lose it).

**Equality contract.** The key struct is only valid where Go's `==` is Kotlin's `equals` for every field:

| Field type | Key |
|---|---|
| `Int`, `Long`, `Short`, `Byte`, `UInt`..., `Char`, `Boolean`, `String` | yes |
| enum, value class over such a type | yes (named Go types) |
| nested data class that is a key itself | yes (its key struct) |
| nullable field (`Int?`, `String?`, `Point?`) | **no**: a nullable value is a Go pointer, compared by address |
| `Float`, `Double` | **no**: Go `==` differs from Kotlin's `equals` (NaN is not equal to itself, `0.0 == -0.0`; a data class compares the bits). Handling it needs a bit-pattern field in the key struct; not done |
| `List`, `Set`, `Map`, arrays, other classes | **no** |
| a data class that declares `equals` / `hashCode` | **no**: the key struct would ignore it |

**`Pair` and `Triple`.** Kotlin's `Pair` / `Triple` are data classes, and are keys when every component is a simple key (Int, Long, ..., String, Char, Boolean, enum, value class; no Float / Double, nullable or class component). The key is the generic struct `rt.PairKey[A, B]` / `rt.TripleKey[A, B, C]` (`rt/tuple_keys.go`), made by `rt.KeyOfPair(p)` / `rt.KeyOfTriple(t)` (a generic method cannot constrain the type arguments of `Pair`, so the conversion to the key is a function) and read back by the method `k.AsValue()`; `String()` and `HashCode()` delegate to the tuple. `Map<Pair<Int, Int>, Char>` is `map[rt.PairKey[int, int]]rune`. Same operations, same loops, `entries` is `rt.EntriesBy(m, rt.PairKey[int, int].AsValue)`.

**Type parameters.** A type parameter is never a map key or set element (`Set<T>`, `Map<K, V>` in a generic declaration are reported where they use it, `TypeMapper.keyProblem`: its Go type `T` would have to be `*Point` and `PointKey` at once). So a generic function, class constructor or member cannot receive a keyed `Set` / `Map` through its type parameters: the declaration is the diagnostic, however it is called (`generic_keyed_unsupported`). Declarations over `List<T>` or a plain `T` are fine with a data class argument. A generic declaration over a concrete keyed type works.

**Other classes.** A **plain class** (final, not data, not value, no `equals` / `hashCode` of its own or inherited) is a key **by identity**, which is Kotlin's default `equals` and what a Go pointer key does: `Map<Node, V>` is `map[*Node]V`, no conversion. Everything else is reported with the reason and the alternatives: a class with its own `equals` / `hashCode`, an open / abstract / sealed class or interface (a subclass may define `equals`), a data class that fails the table above, a `List` or another collection, a nullable key, `Float` / `Double`. The message names the alternatives: an `Int` / `String` / `Char` / `Boolean` / enum / value class key, a data class of such fields, or a field of the class as the key.

**Names.** The key struct is `<Class>Key`, registered with the class's names (`GoNaming`, so a clash is resolved like any other), exported when the class is. The methods are `AsKey` / `AsValue`. Only classes that are a key somewhere in the program (a scan of every type in the user's files, `MapKeys.scan`) get them; no other output changes.

**Operations that are not key-aware are reported, not generated wrong.** A `Set` / `Map` of data class keys given to an intrinsic that is not in `MapKeys.KNOWN_OPERATIONS` (for example `sorted()` of a set of a data class that is `Comparable`) is `unsupported`, because its template would mix key structs and instances.

**Q67 (lookups without `rt`).** `rt.HasKey` and `rt.GetOrDefault` exist because a Go map index with a presence flag is a statement, not an expression. Where the Kotlin code already is a statement the compiler writes it: the condition of an `if` that is exactly `m.containsKey(k)`, `k in s`, `s.contains(k)` or their negation is `if _, ok := m[k]; ok {` (also as an `else if`); `val has = m.containsKey(k)` is `_, has := m[k]`; `val v = m.getOrDefault(k, d)` with a constant or a local variable as `d` is `v, ok := m[k]` followed by `if !ok { v = d }`. The flag is `ok`, or `ok_1` ... when the function has a local of that name. Everywhere else (an argument, an operand of `&&`, a default that is a call) the `rt` function stays, because hoisting a lookup out of an expression would change the order of evaluation.

**Q73 (preallocation).** The fresh-list form of ADR-0004 is `&[]T{...}` and `&make(...)` is not Go, so the stdlib's `ensureCapacity` stays a statement (`slices.Grow`). Where the list is private (a bare slice, which is every result list of the inline `map` / `filter` / `toList`), the two statements `result := []T{}` and `result = slices.Grow(result, n)` that follow each other are one: `result := make([]T, 0, n)` (`IrToGo.presized`). A list that is shared (`*[]T`) keeps the `Grow`.

## Alternatives rejected

- **The data class struct by value as the key (`map[Point]V`, `*p` and `&k`).** Fewer declarations, but the class struct also holds non-constructor state, and a nested data class field is a pointer, which Go compares by address; it would need the key struct for every nested class anyway. One mechanism (the key struct) is simpler.
- **A hash-bucket map (`rt.HashMap`, keys by `hashCode` / `equals`).** The general answer (lists as keys, custom `equals`), but a second map representation that every collection operation, `for` loop and `rt` helper has to know. Owner decision: P-25, for concrete code only, after this.
- **Keeping the instance as the key and a `hash` field.** Go has no user-defined hash for map keys.
- **Float / Double key fields via `math.Float64bits`.** Right in principle (the bits are what Kotlin compares), but the key struct then differs from the class in the field types and the conversions need `rt` or generated helpers. Reported for now (Q218).

## Consequences

- A program that keys a map by a data class gets two extra declarations per class and one `AsKey()` per key operation; reading keys allocates a new instance per key. Hot loops should key by an `Int` (for example `y * width + x`).
- Output of programs that use `containsKey` / `contains` / `getOrDefault` in a statement position changes (no `rt` call); Go output of every inline `map` / `filter` / `toList` with a size known up front changes (`make`, no `slices` import).
- Generic declarations over `Set<T>` / `Map<K, V>` stay unsupported for every key (they were before P-18), reported at the declaration.
