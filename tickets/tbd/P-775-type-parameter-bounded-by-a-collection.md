# P-775 · A type parameter bounded by a collection (`T : List<Int>`, `C : Collection<T>`): Go that does not type-check

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | ADR-0021 (generics), P-720 (`StdlibBounds`) |

## Goal
A type parameter whose bound is a stdlib collection works like a value of the bound, or is a diagnostic at its declaration.

## Evidence
Found by P-767 and its review; the same on `28fdbb99`:

```kotlin
fun <T : List<Int>> c(x: T) = x.size
fun <T, C : Collection<T>> C.second(): Int = this.size
fun main() { println(c(listOf(1, 2))); println(listOf(1).second()) }
```

Internal error: `invalid argument: r (variable of type C constrained by any) for built-in len`.

## Scope
- in: bounds `Iterable`, `Collection`, `List`, `MutableList`, `Set`, `Map` and their mutable forms; reads, loops, inline stdlib calls on the value; several bounds (`where`)
- out: bounds that are interfaces in Go already (P-720)

## Acceptance criteria
- [ ] The program above gives the result of JVM Kotlin or a clear diagnostic at the bound, normal and `--prod`; a golden holds it
- [ ] Never an internal error for a collection bound
- [ ] Definition of Done (CLAUDE.md) satisfied
