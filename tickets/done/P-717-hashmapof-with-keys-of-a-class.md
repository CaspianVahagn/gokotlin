# P-717 · Go that does not compile: `hashMapOf(k to v)` with keys of a class that has its own `equals`

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (maps) |

## Goal
`hashMapOf(..)` works for every key type for which `mutableMapOf(..)` works.

## Evidence
Found by the review of P-712, 2026-12-27 (probe `/var/tmp/sentinel/p712/hm1`); older than 0.21.0-alpha's other changes.

```kotlin
class Q(val n: Int) { override fun equals(other: Any?) = other is Q && other.n == n; override fun hashCode() = n }
fun main() { val h = hashMapOf(Q(1) to "a", Q(2) to "b"); println(h[Q(2)]) }
```

"cannot indirect rt.HashMap[*Q, string]{…}", "implicit assignment to unexported field orderedEntries": the entries are written as a composite literal of the hashed map. `mutableMapOf(Q(1) to "a")` works.
With a data class as the key `hashMapOf(D(1) to "a")` and `linkedMapOf(D(1) to 2)` are a diagnostic (keys stored as key structs, P-18), `mutableMapOf(D(1) to 2)` works.

## Scope
- in: `hashMapOf`, `HashMap(..)`, `linkedMapOf`, `hashSetOf`, `linkedSetOf`, `mutableMapOf`, `sortedMapOf` where it exists, empty and with pairs, with keys that are a class with its own `equals`, a value class, an enum, an interface, `Any`, a type parameter; the same for data class keys if it is little work, else the diagnostic names `mutableMapOf` as the way out
- out: new members of maps

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin, normal and `--prod` (print no order of a hashed map)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `hashMapOf` was missing in the factory table of the hashed map (`HashedCollections`), so its entries were written as a composite literal of `rt.HashMap`; `hashSetOf`, `hashMapOf`, `HashSet`, `HashMap` were missing in `MapKeys.KNOWN_OPERATIONS` (data class keys). `HashMap(original)` of a hashed map was made as an empty map: it is `original.Clone()` (new in `rt`). `sortedMapOf` does not exist.
- Deviations: none. Keys of type `Any` stay refused, as with `mutableMapOf`; a generic function cannot be given a class with `equals` for its key type parameter (P-25, unchanged).
- Findings: none.
- Verification: golden `hashed_map_factories` (new), JVM comparison normal and `--prod`.
