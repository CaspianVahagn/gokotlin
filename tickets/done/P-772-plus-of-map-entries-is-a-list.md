# P-772 · **Silently wrong.** `m.entries + n.entries` is a list: an entry that both have is there twice

| Field | Value |
|---|---|
| Stage / WP | S2, 0.21.0-alpha |
| Depends on | P-767 |
| Route | scout |
| Spec | docs/dialect.md (sets, entries) |

## Goal
A function that gives a `Set` for `m.entries` on the JVM gives the elements of that set, or a diagnostic.

## Evidence
Found by P-767; the same before it:

```kotlin
fun main() {
    val m = mapOf("a" to 1, "b" to 2)
    println((m.entries + m.entries).size)    // JVM: 2, gokotlin: 4
}
```

`Map.entries` was a `List` and is an `EntrySet`, which is a `List`, so `plus` is the one of lists. `toSet()` of entries is a diagnostic already (an entry is no key).

## Scope
- in: `plus` (an element, an `Iterable`, an array, a `Sequence`) of `EntrySet`; a look at every function that Kotlin has for `Set` as well as for `Iterable` (`minus`, `union`, `intersect`, `subtract`, `toMutableSet`)
- out: the entries of a `LinkedHashMap`, unless they show the same

## Acceptance criteria
- [x] The program above gives `2`, or is a diagnostic with a way out that was run; each function of the scope compared with JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
`EntrySet` (P-767) makes an overload of its own possible: `operator fun <E> EntrySet<E>.plus(..)` is more specific than the one of `List`.

## Completion note (2026-12-27)

- `EntrySet` has overloads of its own for `plus` (entry, `List`, `Iterable`, `Set`, array, `Sequence`), `plusElement`, `minus` (the same), `minusElement`, `union`, `intersect`, `subtract` and `distinct`; so has the type of `LinkedHashMap.entries`, the new `LinkedEntries<E> : LinkedValues<E>` (it showed the same). The results are `EntrySet`s (`rt.EntriesPlus` / `EntriesMinus` / `EntriesIntersect`), equal by key and value; `EntrySet.Equals` compares whole entries where a key is there twice.
- The program of the ticket prints `2`. `toSet`, `toMutableSet`, `toHashSet` stay diagnostics (an entry is no Go map key; `toList()` is the way out).
- Not covered: `filter { }.distinct()` of entries is a diagnostic (a `List` of entries, as before); an entry is a copy, so a result does not follow a later write of the map (Kotlin's entry is live, ADR-0004).
- Docs: `docs/dialect.md`, ADR-0021 amendment, `CHANGELOG.md`. Goldens `map_entries_set_operations`, `map_entries_set_values`, `map_entries_set_linked` (outputs from JVM Kotlin, normal and `--prod` compared), `linked_map_mismatch` (type name in a message); `rt/equals_types_test.go`.
