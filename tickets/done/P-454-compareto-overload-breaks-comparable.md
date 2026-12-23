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
- [x] Golden case: `sorted`, `max`, `maxOf`, `sortedBy`, `<` and a generic `T : Comparable<T>` with both overload forms; output identical to JVM Kotlin.
- [x] CHANGELOG (the Go name of such an override changes), dialect.md; Definition of Done (CLAUDE.md) satisfied.

## Notes
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/GoNames.kt`, `nameMembers` / `resolve`.

## Completion note
2026-12-23.

- `GoNaming.nameMembers`: an override of a library method that `rt` finds through a Go interface (`CompareTo`, `Next` / `HasNext`, `Iterator`, `Close`, `Compare`) keeps its name (`Entry.keep`, as P-445 for `String` / `HashCode` / `Equals`). An overload with that Go name in the class, in a base class, in an interface or in a subclass is mangled by its parameters (`CompareTo_String`), so its name is the one it had beside the override before; only the override's name changes.
- `libraryMethodNames` looks at the overrides of the class (inherited ones too) and of its subtypes: one Go method set has one `CompareTo`. A class of the main sources does not look at a subclass of a test source (P-336).
- The export check (ADR-0030) still reports such overloads, with the new names.
- Checked, no fault: `get`, `len`, `invoke`, `contains` with overloads (no Go interface is asked for them); a method of a Go interface with an overload (`sort.Interface`, `len(x: Int)` is `Len_2`, as before).
- Deviation: the golden has `maxOf { it.n }`; `maxOf { it }` with a `Comparable` result does not resolve in the stdlib (finding).
- Tests: golden `overload_beside_compare_to`, its output is that of JVM Kotlin 2.4.21 (run with the embedded compiler). Further programs compared with JVM Kotlin the same way: generic, private, internal, abstract, sealed, value class, object, exception, interface with a default method, interface delegation; a class of another package was run without that comparison.
- Verification (targeted): 248 golden cases pass, no existing golden changed; `ExportNamingTest` pass; launcher check up to date; e2e `go_slice_func_fields`, `go_map_struct_fields`, `nats_client`, `third_party` pass; copies of the five sample projects build. The full gate is pending at the sentinel.
