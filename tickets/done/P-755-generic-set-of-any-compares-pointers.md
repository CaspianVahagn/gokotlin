# P-755 · Silently wrong: a generic set of `T` = `Any` or `Comparable<*>` compares pointers

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (Keys of a Map or a Set), docs/adr/0068-any-pass-through-not-type-guessing.md (point 1) |

## Goal
A generic declaration that keeps its `Set<T>` / `Map<T, _>` to itself gives the result of JVM Kotlin for `T` = `Any` / `Comparable<*>`, or the call is a diagnostic.

## Evidence
Found by P-741. `setOf<Any>(..)` is refused, but the generic form compiles to a Go map of `any`:

```kotlin
data class P(val k: Int)
fun <T> count(xs: List<T>): Int = xs.toSet().size
fun main() {
    println(count<Any>(listOf(P(1), P(1))))              // JVM 1, Go 2
    println(count<Comparable<*>>(listOf(1.5, 1.5)))      // right
    println(count<Any>(listOf(listOf(1), listOf(1))))    // JVM 1, Go panics: hash of unhashable type []int
}
```

## Scope
- in: type arguments whose Go type is `any`, for a `T` used as a key
- out: exception types (P-741), interfaces and open classes of the program (reported today)
- A refusal of every `T` = `Any` would refuse right programs (`count<Any>(listOf(1, "a"))`): an owner decision, or refuse only where the program has classes that the Go map compares otherwise (which misses lists).

## Acceptance criteria
- [x] The result of JVM Kotlin, or a diagnostic
- [x] Definition of Done (CLAUDE.md) satisfied (full suites: with the gate, P-754)

## Decision
Owner, 2026-12-27: refused with a clear error (never silently wrong, ADR-0068), as `setOf<Any>(..)` and a data class as `T` are today. That some programs that are right today no longer compile is accepted. P-741 and P-755 are done together.
- The message names a way out that really compiles and gives Kotlin's result: a concrete element type (`List<Exception>`), a key of an allowed type, or `distinctBy { }` / a list where that works. Each one is checked with a program.
- `T` that is not a key (`fun <T> first(xs: List<T>)`) is not affected.

## Completion note
- Date: 2026-12-27
- Summary: a key `T` is reported for `Any`, `Any?`, `Comparable<*>`, `Number` (written or inferred, through generic declarations, function references, supertypes, library headers). The supertype check (`class Seen : Base<Any>()`, also with a data class or list) and the key check for library headers were missing for every type argument and are added. Goldens `generic_key_any_unsupported`, `generic_key_exception_unsupported`, `generic_key_way_out`; `LibraryGenericKeyTest`; `exception_identity_keys` counts with a concrete `List<Throwable>`.
- Deviations from ticket/spec: none. Refused although right before: `count<Any>(listOf(1, "a"))`, `count<Comparable<*>>` / `count<Number>` without NaN, data or collection values; `Any` keys of linked collections were wrong too.
- Findings: P-756 (generic key of a `MutableList` / `Set` / `Map` / array / function), P-757 (arrays in `Any` compare by content).
- Verification: comparison programs against JVM Kotlin (normal and `--prod`), unit tests of backend, driver and frontend-bridge, `checkStdlib`, the key and library goldens.
