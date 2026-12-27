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
- [x] The program above gives the result of JVM Kotlin or a clear diagnostic at the bound, normal and `--prod`; a golden holds it
- [x] Never an internal error for a collection bound
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `CollectionBounds` (a pass after the full inliner) casts a value of a `T` that is bounded by a collection to its bound where a collection is expected; the Go parameter stays `any`. Works for `Collection`, `List`, `MutableList`, `Set`, `MutableSet`, `Map`, `MutableMap`, `ArrayDeque`, `LinkedHashSet`, `LinkedHashMap` (and their aliases), nullable bounds and values, `where`, a bound through another parameter, functions, extension properties and classes. A `T` that is handed back is the object that the caller gave. A type argument of another Go type than the bound's (`List<Sq>` for `T : List<Shape>`): the function is called with the bound where `T` is only the type of parameters, else a diagnostic at the call; the same for `Set` as `Collection`, for `MutableCollection<..>` and `List<*>`, which have no Go type. The header of a library records the parameters that its bodies cast (`casts=T`). `Iterable` as a bound is as P-720 left it: a class that implements it works, a list is a diagnostic. Goldens `bound_collection`, `bound_collection_rejected`, `bound_collection_library`.
- Deviations from ticket/spec: the diagnostic is at the call (or the class) that gives the type argument, not at the bound: the declaration itself is right for other arguments. New overload `Collection<T>.asSequence()` in the stdlib (a value declared `Collection<T>` had none: internal error). [ADR-0003](../../docs/adr/0003-generics.md) names the representation.
- Findings: none open.
- Verification: the program of the ticket and 935 generated functions (25 kinds of bound, about 110 uses of a list, 80 of a set, 49 of a map) against JVM Kotlin, normal and `--prod`, without a difference; see P-771 for the tests that both tickets share.
