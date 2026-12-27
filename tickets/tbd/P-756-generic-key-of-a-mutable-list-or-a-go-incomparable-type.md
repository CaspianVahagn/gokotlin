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
- [ ] The result of JVM Kotlin, or a diagnostic
- [ ] Definition of Done (CLAUDE.md) satisfied
