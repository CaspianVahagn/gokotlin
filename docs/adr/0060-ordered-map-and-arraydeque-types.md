# 0060 · `LinkedHashMap`, `LinkedHashSet` and `ArrayDeque` are types of their own

## Status

Accepted (owner decision 2026-12-25; research `docs/research/2026-12-stdlib-audit/adr-collections.md` A2, A3). Implemented: P-499 (`ArrayDeque`), P-506 (linked maps and sets). Amends D14, Q197, Q370 and ADR-0004.

## Date

2026-12-25

## Context

A `Map<K, V>` is a Go `map[K]V` without insertion order (D14, Q197). `LinkedHashMap()` compiles since P-62 as an alias of `MutableMap` and does not keep the order that its name promises; the program gets no message. An `ArrayDeque` does not exist; in Kotlin it is a `MutableList`, here that is `*[]T` (ADR-0004), and a ring buffer is not one slice.

## Decision

1. **`mapOf`, `mutableMapOf`, `HashMap`, `setOf`, `mutableSetOf` stay Go maps** without insertion order (D14).
2. **`LinkedHashMap<K, V>` / `linkedMapOf` and `LinkedHashSet<T>` / `linkedSetOf` keep insertion order.** They are types of `rt` (`*rt.LinkedMap[K, V]`: a slice of entries and a `map[K]int`), not aliases.
3. **`ArrayDeque<E>` is a ring buffer of `rt`** with O(1) at both ends. It is an `Iterable` with members of its own, not a `MutableList`.
4. **A collection whose storage is neither a slice nor a Go map converts to `List` / `Map` / `Set` only by an explicit copy** (`toList()`, `toMap()`, `toSet()`, `toMutableMap()`). Every implicit use, also as a `MutableMap`, a property type or an argument for Go, is a diagnostic that names the copy: an implicit one would lose the order, and writes to it, without a message.
5. Keys that are compared by `equals` keep their hashed collection (ADR-0043), which is ordered already.
6. `sortedMapOf`, `toSortedMap` and the sorted sets are JVM-only in Kotlin and stay out; `m.keys.sorted()` covers the reading case.

## Consequences

- **Breaking:** `val m: MutableMap<K, V> = LinkedHashMap()` is a diagnostic. The launcher (`Serve.kt:306`, `Binding.kt:589`) and the golden `collection_aliases` change to `mutableMapOf()`.
- `docs/dialect.md`, the plan (D14), the won't-fix row Q197 / Q370 in `CHANGELOG.md` and `guide/collections.mdx` change with the implementation, not before.

## Implementation (P-506)

- **Go types.** `*rt.LinkedMap[K, V]` / `*rt.LinkedSet[T]` where Go's `==` on the key is Kotlin's `equals` (numbers, strings, `Boolean`, `Char`, enums, classes without `equals`, value classes over them, a type parameter). Every other key, also a data class, `Pair` or nullable one, is `*rt.HashMap[K, V]` / `*rt.HashSet[T]`, the key stored as it is, without the key struct of ADR-0024.
- **For the frontend** `LinkedHashMap` and `LinkedHashSet` are interfaces that are no subtypes of `MutableMap` and `MutableSet`, so Kotlin's own type check finds every implicit conversion, and `LinkedMismatch` adds the copy to its message. `keys`, `values` and `entries` are live views (`rt.LinkedView[E]`).
- **One body per function (ADR-0064).** The functions that a `Map` and a linked map share have a receiver `MapLike` / `MutableMapLike` / `SetLike` / `MutableSetLike` of the stdlib. These have no Go type; the lowering `LikeReceivers` replaces them by the class of the argument before the call is inlined. A program that declares one gets a diagnostic.
- **Functions that make a new map** (`filter`, `+`, `mapValues`) return a `Map`, for a linked receiver too: one return type per body. The forms with a destination keep the order.
- **JSON.** `rt/linkedjson` marshals in insertion order. It is a package of its own because `encoding/json` in `rt` adds about 0.3 MB to every program (3.01 to 3.32 MB); the generated code imports it when a file with such a collection imports `encoding/json`. Without it `MarshalJSON` returns an error, where `rt.HashMap` gave `{}` before.

### Speed and memory (experiment E5)

Ryzen 7 3700X, Go benchmark `BenchmarkLinkedMap` in `rt`, `Int` keys and values, 1000 entries, two runs on a shared machine: read the ratios, not the times.

| | `map[K]V` | `rt.LinkedMap` | `rt.HashMap` |
|---|---|---|---|
| lookup | 10.6–11.0 ns | 11.5 ns | 127–143 ns |
| build | 97–109 µs, 20 allocations | 142–149 µs, 35 allocations | 145–166 µs, 2002 allocations |
| walk | 9.3–9.5 µs | 4.7 µs | not measured |
| add one, remove the oldest | 64–66 ns | 127–171 ns | not measured |
| memory per entry, 1000 entries | 34 B | 67 B | 128 B |
| memory per entry, 100000 entries | 24 B | 53 B | 98 B |
| memory of a map of 10 entries | 395 B | 842 B | 1290 B |

## Alternatives rejected

- **An implicit copy where a `Map` is expected.** Silently wrong for a `MutableMap`.
- **`Map` as an interface.** Works everywhere, but gives up D14 and readable Go (rejected in ADR-0043 too).
- **Only a diagnostic for `LinkedHashMap`.** Cheaper, but programs that need an order have to keep a list of keys.
- **`ArrayDeque` as an alias of `MutableList`.** `addFirst` would be O(n), against the purpose of the type.
