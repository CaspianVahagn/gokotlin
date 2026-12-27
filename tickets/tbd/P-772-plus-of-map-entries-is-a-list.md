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
- [ ] The program above gives `2`, or is a diagnostic with a way out that was run; each function of the scope compared with JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
`EntrySet` (P-767) makes an overload of its own possible: `operator fun <E> EntrySet<E>.plus(..)` is more specific than the one of `List`.
