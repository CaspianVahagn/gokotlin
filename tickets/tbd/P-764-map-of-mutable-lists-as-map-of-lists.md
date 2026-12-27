# P-764 · A `MutableMap<K, MutableList<V>>` returned as `Map<K, List<V>>`: internal error in a generic function

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | - |
| Route | scout |
| Spec | docs/dialect.md (widening of maps) |

## Goal
The usual hand-written `groupBy` compiles, or is refused with a diagnostic at its position. Never Go that does not type-check.

## Evidence
Found in the review of P-741 / P-755 (2026-12-27); older than these tickets (the same on `d4a7b61f`).

```kotlin
fun <K, V> index(xs: List<V>, key: (V) -> K): Map<K, List<V>> {
    val m = mutableMapOf<K, MutableList<V>>()
    for (x in xs) m.getOrPut(key(x)) { mutableListOf() }.add(x)
    return m
}
```

`internal error: cannot use m (variable of type map[K]*[]V) as map[K][]V value in return statement`. The same with `Int` and `String` for `K` and `V` is a diagnostic (`a map of kotlin.collections.MutableMap as kotlin.collections.Map ...`), printed twice and naming the map types instead of the value types.

## Scope
- in: generic and concrete, `return`, argument, assignment, property; `MutableSet` / `MutableMap` values; the double message and its wording
- in: decide whether a copy is right (Kotlin's result is a view: later changes of `m` are seen); if not provably unobservable, a diagnostic with a way out that was run

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin, or a diagnostic golden, for each form
- [ ] Definition of Done (CLAUDE.md) satisfied
