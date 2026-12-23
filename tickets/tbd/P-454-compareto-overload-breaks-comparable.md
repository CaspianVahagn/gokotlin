# P-454 · A second `compareTo` in a `Comparable` class renames the Go method, so sorting it throws `ClassCastException`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening, noticed in P-445, confirmed by the sentinel 2026-12-23) |
| Depends on | P-445 |
| Route | major |
| Spec | docs/dialect.md ("Method names that Go looks for", overload mangling) |

## Goal
The override of `Comparable.compareTo` keeps the Go name that `rt` looks up, whatever overloads the class has.

## Scope
- in:
  - Repro (compiles, throws at run time):

    ```kotlin
    class P(val n: Int) : Comparable<P> {
        fun compareTo(s: String): Int = 99
        override fun compareTo(other: P): Int = other.n - n
    }
    fun main() { println(listOf(P(1), P(3), P(2)).sorted().map { it.n }) }
    ```

    Expected `[3, 2, 1]`. Actual: `ClassCastException: *main.P cannot be cast to kotlin.Comparable`. The overloads are mangled `CompareTo_String` and `CompareTo_P`, and `rt` looks for `CompareTo`. The same with `operator fun compareTo(x: Int)` next to the override.
  - The override yields to no overload: it is `CompareTo`, the other one is mangled (as P-445 does for `toString`, `equals`, `hashCode`: `Entry.keep`).
  - Check the other methods that `rt` or generated code look up by name or through a Go interface (`Next` / `HasNext` of an iterator, `Iterator`, `Get` / `Len` of a collection, `Close`, `Invoke`) for the same.
- out: `c.compareTo(x)` on a value of the static type `Comparable<P>` (diagnostic "has no Go mapping" today).

## Acceptance criteria
- [ ] Golden case: `sorted`, `max`, `maxOf`, `sortedBy`, `<` and a generic `T : Comparable<T>` with both overload forms; output identical to JVM Kotlin.
- [ ] CHANGELOG (the Go name of such an override changes), dialect.md; Definition of Done (CLAUDE.md) satisfied.

## Notes
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/GoNames.kt`, `nameMembers` / `resolve`.
