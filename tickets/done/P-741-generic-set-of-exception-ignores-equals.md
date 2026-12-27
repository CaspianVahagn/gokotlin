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
- [x] The result of JVM Kotlin, or a diagnostic
- [x] Programs without such a class keep their Go
- [x] Definition of Done (CLAUDE.md) satisfied (full suites: with the gate, P-754)

## Notes (2026-12-27): stopped, an owner decision
The generic has one Go body with a Go map for every `T`, so there is no result without a second copy of it. Options:

1. **Refuse** the call where an exception class of the compile below the type argument has its own `equals` / `hashCode` (a data class does): the message names the class and the way out (the concrete type, `fun count(xs: List<Exception>)`, is an `rt.HashSet`). Built and tried, then taken out: it also refuses programs that are right today, among them the golden `exception_identity_keys` (`count<Throwable>` of a list without two equal values, in a program with such a class). No cost for other programs. The patch is `/var/tmp/sentinel/p741/refuse.patch` with two goldens beside it.
2. **A second Go copy of the generic** with an `rt.HashSet` for these type arguments: right result, no refusal; a new mechanism (the size of a `major` ticket).
3. **Every generic set of `T` as `rt.HashSet`**: slows generic sets of all other types; against the rule of this wave.
4. **Won't fix** (CHANGELOG): the case needs an exception class with `equals`, a generic of the program that keeps a set or map of `T` to itself, an exception type for `T`, and two equal instances in it.

The scout's suggestion is 4 or 1: 1 if a silently wrong result counts more than the refused right programs.

## Decision
Owner, 2026-12-27: refused with a clear error (never silently wrong, ADR-0068), as `setOf<Any>(..)` and a data class as `T` are today. That some programs that are right today no longer compile is accepted. P-741 and P-755 are done together.
- The message names a way out that really compiles and gives Kotlin's result: a concrete element type (`List<Exception>`), a key of an allowed type, or `distinctBy { }` / a list where that works. Each one is checked with a program.
- `T` that is not a key (`fun <T> first(xs: List<T>)`) is not affected.
- A built version: `/var/tmp/sentinel/p741/refuse.patch` and the goldens beside it (line 66 of golden `exception_identity_keys` has to change).

## Completion note
- Date: 2026-12-27
- Summary: `TypeMapper.keyArgumentProblem` reports a stdlib exception type argument of a key `T` where an exception class of the program or a library below it has an own `equals` / `hashCode` (local, anonymous and private library classes too: library headers record `ownEquals=` and `keys=`). Done with P-755.
- Deviations from ticket/spec: none. Programs without such a class keep their Go.
- Findings: P-756, P-757 (see P-755).
- Verification: see P-755.
