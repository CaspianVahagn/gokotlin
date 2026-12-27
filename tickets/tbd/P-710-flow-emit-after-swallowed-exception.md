# P-710 · A flow body that swallows an exception and emits again: operators in between, and an exception of the collector

| Field | Value |
|---|---|
| Stage / WP | S7, 0.21.0-alpha |
| Depends on | P-702 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
A flow body that swallows an exception of `emit` and emits again behaves as on the JVM, without a cost for every `emit`.

## Evidence
Left by P-702, 2026-12-27 (probe `p702/a` of the triage). Both are silently different.

1. `flow { try { emit(1) } catch (e: Exception) { }; emit(2) }.map { println("map $it"); it }.first()`: the JVM throws in the second `emit` of the body, gokt runs the lambda of `map` (`filter`, `onEach`) once more for 2 and throws at `first`.
2. `flow { try { emit(1) } catch (e: Exception) { }; emit(2) }.collect { println(it); if (it == 1) error("x") }`: the JVM throws `IllegalStateException` (`Flow exception transparency is violated`) in the second `emit`, gokt lets it through.

## Scope
- in: the two cases
- out: programs without a swallowed exception must not get slower. Measured by P-702 for a flag per `emit` in `rt.NewFlow`: 8.8 ns to 11.3 ns for an `emit` (a `defer` 18.8, a comparison of contexts 12.4), a flow of one element 15.3 to 18.9 ns.

## Acceptance criteria
- [ ] Goldens with the output of JVM Kotlin for what is fixed
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
The compiler sees whether a `flow { }` body has a `try` with a `catch` or `finally` around an `emit`: only such a body needs the check.
