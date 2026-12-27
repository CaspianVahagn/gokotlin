# P-741 · A generic declaration with a set of `T` ignores the `equals` of an exception class

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (Identity of exceptions) |

## Goal
The `equals` / `hashCode` of an exception class counts in the sets of a generic declaration instantiated with a stdlib exception type.

## Evidence
Found by P-729; the same before it. `T` is a plain Go map key, so the map compares pointers:

```kotlin
class Keyed(val k: Int) : Exception("k") {
    override fun equals(other: Any?) = other is Keyed && other.k == k
    override fun hashCode() = k
}
fun <T> count(xs: List<T>): Int = xs.toSet().size
fun main() = println(count<Exception>(listOf(Keyed(1), Keyed(1))))   // JVM 1, Go 2
```

## Scope
- in: a type argument that is a stdlib exception type for a `T` used as a key, where an exception class of the program has its own `equals` / `hashCode`
- out: interfaces and open classes of the program as `T` (reported today)

## Acceptance criteria
- [ ] The result of JVM Kotlin, or a diagnostic
- [ ] Programs without such a class keep their Go
- [ ] Definition of Done (CLAUDE.md) satisfied
