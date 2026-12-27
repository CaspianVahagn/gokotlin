# P-756 · A generic key of a `MutableList` compares pointers; of a `Set`, `Map`, array or function it is Go that does not type-check

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (Type arguments of a generic key) |

## Goal
A `T` used as a key is reported for every type argument whose Go type does not compare as Kotlin's `equals`.

## Evidence
Found by P-755; the same before it. With `fun <T> count(xs: List<T>): Int = xs.toSet().size`:
- `count(listOf(mutableListOf(1), mutableListOf(1)))`: JVM 1, Go 2 (**silently wrong**)
- `count(listOf(setOf(1), setOf(1)))`, also `mutableSetOf`, `mapOf`, `arrayOf`, `intArrayOf`, `sequenceOf`, a lambda: `gokt: internal error ... does not satisfy comparable`

The direct forms (`setOf(mutableListOf(1))`) are reported.

## Scope
- in: these type arguments, at the same places as P-755 (`TypeMapper.keyArgumentProblem`), with a way out that was run
- out: `Any` and exceptions (P-755, P-741)

## Acceptance criteria
- [x] The result of JVM Kotlin, or a diagnostic
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `TypeMapper.keyArgumentProblem` also reports a key `T` = `MutableList`, `Set`, `Map`, `Iterable`, `ArrayDeque`, the linked collections, `Map.Entry` / `IndexedValue` of such values, a value class over one, arrays, functions, `Sequence`, `Comparator`, at the places of P-755 (written, inferred, nested generics, supertypes, function references, library headers). Types are written as in Kotlin (`(Int) -> Int`), each message names a way out that was run. Goldens `generic_key_collection_unsupported`, `generic_key_collection_way_out`; `LibraryGenericKeyTest`.
- Deviations from ticket/spec: arrays, functions and sequences are refused, not keyed by identity (Go cannot use them as map keys); the message names a wrapper class.
- Findings: P-765 (`Key(compareBy { })` infers the Go type of the implementation).
- Verification: comparison programs against JVM Kotlin (normal and `--prod`), unit tests of backend, driver, frontend-bridge, `:stdlib:checkStdlib`, the key goldens. Full suites: with the gate (P-754).
