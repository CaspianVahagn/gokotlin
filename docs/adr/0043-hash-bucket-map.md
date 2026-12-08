# 0043 · Keys by `hashCode` / `equals`: `rt.HashMap` and `rt.HashSet`

## Status

Accepted (P-25, Q11).

## Date

2026-12-08

## Context

`Map<K, V>` is `map[K]V` and `Set<T>` is `map[T]struct{}` (D14, ADR-0004); a Go map compares its keys with `==`. ADR-0024 (P-18) made the keys work whose Go `==` is Kotlin's `equals`: primitives, `String`, enums, value classes, data classes of such fields (key structs), plain classes (identity). Every other key was a diagnostic: a `List` (`Set<List<Int>>`, `groupBy { it.sorted() }`), a class with its own `equals` / `hashCode`, a data class with a `List` / `Double` / nullable field, an open class or interface, a `Double`. The owner asked for them on 2026-12-08 (P-25, deferred until then).

## Decision

1. **A key that is not a plain, key-struct or identity key is stored in `*rt.HashMap[K, V]` / `*rt.HashSet[E]`** (`rt/hashmap.go`). The compiler decides per type, at compile time (`TypeMapper.isHashKey`): every program that compiled before keeps its Go map and its output byte for byte; only programs that were `unsupported` change.
2. **Which keys.** A `List` / `Collection` / `Iterable` (compared by its elements), `Float` / `Double` (compared by bits, as Kotlin's boxed `equals`), a `Pair` / `Triple` with any component, any class or interface of the program that is not a plain / key-struct / identity key (own `equals`, a data class that fails the ADR-0024 table, an open or abstract class, an interface), a value class over such a type. Still reported: a nullable key (a Go pointer, `Int?`), an array, a `Set` / `Map` as a key, a `MutableList` as a key (a mutable key; the hash would change under the map).
3. **Representation.** `HashMap[K, V]` keeps the entries in a slice in **insertion order** (removed entries are marked and dropped when they are more than half) and `buckets map[int][]int`, a hash to the indexes of its entries. The hash is `rt.HashCode(key)` (the generated `HashCode` method of a class, Kotlin's hash of a `String` / `Int` / `List`) and the comparison `rt.Equals` (the generated `Equals` method, structural for a `List`). `HashSet[E]` is a `HashMap[E, struct{}]`. The type is a pointer, so a `MutableMap` is shared like a Go map. Printing is Kotlin's (`{a=1}`, `[x, y]`), `==` and `hashCode()` are the structural ones (the methods `String`, `Equals`, `HashCode`).
4. **Insertion order is what the type does, not what it promises.** The Go-map form of `Map` / `Set` stays unordered (Q197), so a program must not rely on the order of either. The hashed form keeps insertion order because it costs one slice and makes the output of a program equal to Kotlin's (a `LinkedHashMap`) without sorting.
5. **Operations.** A table of the operations that have a hashed form (`codegen/HashedCollections.kt`, templates in the `@GoIntrinsic` language): `m[k]`, `m[k] = v`, `put`, `remove`, `containsKey`, `getOrDefault`, `getValue`, `k in s`, `add`, `remove`, `size`, `isEmpty`, `clear`, `keys`, `values`, `entries`, the literals (`setOf`, `mapOf`, `emptySet`, `mutableMapOf`, `HashSet()` ...), and the `for` loops (`for (k in s)`, `for ((k, v) in m)`: `range s.All()` over an `iter.Seq`). Everything the stdlib writes with them is inline Kotlin and works: `groupBy`, `associateBy`, `associateWith`, `toSet`, `distinct`, `filter`, `map`, `mapValues`, `getOrPut`, `plus` ... Any other intrinsic on such a collection (`sorted()` of a set of `Double`, a Go function taking a map) is an `unsupported` diagnostic that lists what works, never wrong Go (as for key structs, ADR-0024).
6. **Concrete code only.** A generic declaration that uses its type parameter as a key (`fun <K> f(s: Set<K>)`, `Registry<T>` with a `Set<T>`) is `[K comparable]` over a Go map. A call that instantiates it with a hashed key (`f(setOf(listOf(1)))`) is a diagnostic at the call (`argumentProblem`), like the key structs of ADR-0024; the declaration over the concrete key type works. A Go function (binding stub) that takes a `Map` / `Set` of such keys is a diagnostic as well: its parameter is a Go map. A `List<T>` or a plain `T` with a hashed key is not affected.

## Alternatives rejected

- **A second representation inside generic code** (a `Map` interface over both forms in `rt`). Every generic function over `Map<K, V>` would pay an interface call for the case of one program in a hundred, and the Go-map fast path of `map[K]V` would be lost for the code that has no such key.
- **Interning the key to a comparable handle** (`unique`-style canonical pointer, a normal Go map keyed by the handle). The templates of every operation would stay, but the intern table lives as long as the program (a leak for a long-running server) and the handle needs a global per key type.
- **Hashing with reflection only (`fmt.Sprint` as key).** Wrong for `equals` that is not the text.
- **Sorted output order for printing** (what the Go-map form does, `collectionString`). Kotlin prints insertion order for a `LinkedHashMap`, which the hashed form has anyway.

## Consequences

- A lookup costs `rt.HashCode` (reflection for a `List`, a type switch for a class) and `rt.Equals` per probe; use an `Int` / `String` / key-struct key in a hot loop (ADR-0024 hints stay).
- The key is held as given: a `MutableList` mutated after `add` is a Kotlin bug here as well; a `List` key is the slice header, so appending to the list it came from can alias.
- `Set` / `Map` values of these keys print and compare structurally and hash like Kotlin (`Set.hashCode` = sum of the element hashes), so they can be elements of other collections (`List<Set<List<Int>>>`).
- ADR-0024's table of keys that are "reported" shrinks to the list in point 2.
