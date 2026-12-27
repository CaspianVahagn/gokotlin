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
- [ ] The program above gives the result of JVM Kotlin; `Box(m.entries) == Box(n.entries)` of two maps with the same entries stays `true`
- [ ] Definition of Done (CLAUDE.md) satisfied
