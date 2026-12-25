# 0060 · `LinkedHashMap`, `LinkedHashSet` and `ArrayDeque` are types of their own

## Status

Accepted (owner decision 2026-12-25; research `docs/research/2026-12-stdlib-audit/adr-collections.md` A2, A3). Not implemented yet: P-506, P-499. Amends D14, Q197, Q370 and ADR-0004.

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

## Alternatives rejected

- **An implicit copy where a `Map` is expected.** Silently wrong for a `MutableMap`.
- **`Map` as an interface.** Works everywhere, but gives up D14 and readable Go (rejected in ADR-0043 too).
- **Only a diagnostic for `LinkedHashMap`.** Cheaper, but programs that need an order have to keep a list of keys.
- **`ArrayDeque` as an alias of `MutableList`.** `addFirst` would be O(n), against the purpose of the type.
