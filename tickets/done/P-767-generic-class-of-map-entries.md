# P-767 · A generic class made from `m.entries` has the Go type of the entry set: Go that does not type-check

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (`m.entries` is a List of `Map.Entry`; `rt.EntrySet`, P-481) |

## Goal
A generic class or function given `m.entries` compiles wherever its result is used, and the entries keep the `equals` of Kotlin's set of entries.

## Evidence
Found by P-765; the same on `af538668`:

```kotlin
class Key<V>(val value: V)
fun main() {
    val m = mapOf(1 to "a")
    println(listOf(Key(m.entries), Key(m.entries)).size)    // JVM: 2
}
```

`internal error: cannot use NewKey(rt.Entries(m)) (value of type *Key[rt.EntrySet[int, string]]) as *Key[[]rt.Entry[int, string]] value in array or slice literal`.

## Scope
- in: values of the type of `m.entries` whose Go type is `rt.EntrySet[K, V]`, not the `[]rt.Entry[K, V]` of their Kotlin type
- out: the interfaces, func types and channels of P-765

## Notes
Not solved by P-765 on purpose. Its way, the type argument (`NewKey[[]rt.Entry[int, string]](..)`), would make the entries a plain list: `Box(m.entries) == Box(n.entries)` and `same(m.entries, n.entries)` are right today because Go infers `rt.EntrySet`, and would then depend on the random order of a Go map (**silently wrong**). A Go type of its own for `m.entries` in `TypeMapper`, or the `rt.EntrySet` as the type argument and in the list, keeps it.

## Acceptance criteria
- [x] The program above gives the result of JVM Kotlin; `Box(m.entries) == Box(n.entries)` of two maps with the same entries stays `true`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `m.entries` has a type of its own, `EntrySet<Map.Entry<K, V>>` (stdlib, a `List`), which is `rt.EntrySet[K, V]` in Go in every position (`TypeMapper.collectionType`); `Collection<Map.Entry<K, V>>` is the same Go type. The program of the ticket gives 2, and the entries of two maps are equal in any order in generic classes, lists, pairs, maps, properties, results, parameters and as an `Iterable`. That was **silently wrong** outside of a direct `==`, not only in the generic class. An entry of a wider value type is converted (`rt.Widen`). `rt.Equals` of a list of entries and an entry set is false on both sides: it was true in about 5 % of the runs, when both had one order. Goldens `map_entries_values`, `map_entries_library`, `entry_tuple_widen_unsupported`.
- Deviations from ticket/spec: a type of its own instead of the type argument, see the amendment of [ADR-0021](../../docs/adr/0021-generics-representation-p17.md). A list of entries held as a declared `Collection` of them is compared as a set (Q1475).
- Findings: Q1475 (owner), P-772 (`m.entries + n.entries` is a list).
- Verification: the program of the ticket and the probes against JVM Kotlin, normal and `--prod`; the golden program 1000 times and two probes 400 times without a difference; 372 affected golden cases, 165 of them also with `--prod`; unit tests of backend, driver and frontend-bridge; `checkStdlib`; `launcherSync` (no change in `gokt/`); `go vet`, `go test` of `rt`. Not run: the full suites, e2e, benchmarks (gate, P-754).
