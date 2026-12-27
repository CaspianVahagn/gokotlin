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
- [x] Golden with the output of JVM Kotlin, or a diagnostic golden, for each form
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `codegen/OwnedMaps.kt` decides on the lowered IR whether a local map of mutable lists is held or changed by anything after the use; where not, `rt.MapOfLists` / `rt.MapValues` (`rt.HashMapOfLists` / `rt.HashMapValues` for keys stored by `equals`, order kept) copy the map without the elements. Elsewhere one diagnostic with the full types and the copy to write. `MutableSet` and `MutableMap` values of one Go type stay the same map. The other map messages got full types and the copy to write.
- Also fixed, needed by the way out for nested maps: `LiveMapEntries` read the entry of a map inside the lambda of another map's function from the outer map (**silently wrong**, zero values; golden `map_entry_nested_loops`); a `MutableList<MutableList<V>>` as a `List<List<V>>` in a generic function was an internal error, now the diagnostic of the concrete form.
- Deviations from ticket/spec: "printed twice" was the comparison script, the compiler printed it once. The analysis is conservative: some right programs are refused (a list variable used for two keys, a map read by a function and changed afterwards).
- Goldens: `map_of_lists`, `map_of_lists_unsupported`, `map_of_lists_way_out`, `map_entry_nested_loops`; changed texts in `list_function_box_widen_unsupported`, `pair_map_widen_unsupported`, `result_widened_unsupported`, `sequences_widened_unsupported`, `widen_nullable_primitive_map`.
- Verification: comparison programs against JVM Kotlin (normal and `--prod`), 294 related goldens, unit tests of backend, driver, frontend-bridge, `:stdlib:checkStdlib`, `go vet` / `go test` in `rt`. Full suites: with the gate (P-754).
