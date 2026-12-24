# P-467 · `getOrPut` keeps a null value

| Field | Value |
|---|---|
| Stage / WP | S5 (stdlib) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (maps) |

## Goal
`m.getOrPut(k) { v }` puts the default when the key is missing **or its value is null**, as Kotlin does.

## Evidence (0.18.0-alpha, reproduced)
```kotlin
fun main() {
    val m = mutableMapOf<String, Int?>("a" to null)
    println(m.getOrPut("a") { 1 })
    println(m["a"])
}
```
Prints `null` twice; Kotlin prints `1` twice. **Silently wrong.** `stdlib/src/kotlin/collections/MutableCollections.kt` (`getOrPut`) tests `containsKey(key)`.

## Scope
- in: the null test for a nullable `V`; for a non-null `V` one lookup on a hit (`x, ok := m[k]; if !ok { x = v; m[k] = x }`) instead of two; a check of `getOrElse`, `getOrDefault` and `computeIfAbsent`-like functions for the same mistake.
- out: the other findings of [the smell analysis](../../docs/research/2026-12-generated-go-smells/README.md).

## Acceptance criteria
- [x] golden with the repro, a missing key, a present non-null value, and a nullable reference type as `V`
- [x] a nil Go map field still panics on the write (P-455), and a `map[K]Struct` still writes to Go (P-452)
- [x] `docs/dialect.md` row of `getOrPut` updated
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
`defaultValue` may change the map; Kotlin reads the key once, then calls it, then puts. Found in gokt-mqqt's generated Go.

## Completion note

**2026-12-24.** Two overloads in `MutableCollections.kt`: `<K, V>` tests `this[key] == null` (Go `if m[k] == nil`), `<K, V : Any>` (chosen by the frontend for values that are never null) keeps the P-337 form on `containsKey`. `getOrDefault` (present null is returned, as `java.util.Map`), `getValue` and `putIfAbsent` were checked and are right; `getOrElse` and `computeIfAbsent` of a map do not exist in the stdlib.

Open: for a non-null `V` a hit still does two lookups (`if _, ok := m[k]; !ok` and `m[k]`). The one-lookup form `current, ok := m[k]` + `if !ok { .. }` was tried: the compiler writes it with an extra result variable and `else` branch at every call, and as a statement an empty `else`, so the readable form stays (allowed by the brief).

Verification: golden `map_getorput_null` (repro, missing, present, nullable reference, type parameter, hashed and data class keys, a block that changes the map), `goldenTest` 748 passed; one other golden changed, `nullable_ref_into_iface_collection` (a `Map<String, Named?>`, so `if m["k"] == nil` now); nil Go map and `map[K]Struct` behaviour is the unchanged non-null overload (`go_nil_map_write`).

