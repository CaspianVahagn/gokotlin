# P-415 · Stdlib gaps: `Set.sortedBy`, `replace(Char, Char)`, `replaceFirstChar`, List destructuring, `Double.NaN`, `String.toList()`, `HashMap(capacity)` (Q606, Q610, Q778)

| Field | Value |
|---|---|
| Stage / WP | pre-beta (open-questions decisions, owner 2026-12-19) |
| Depends on | — |
| Route | drone |
| Spec | stdlib/src/kotlin (collections, text); docs/dialect.md (stdlib lists) |

## Goal
Natural Kotlin from the docs and gokt-1brc compiles: the remaining gaps of Q606 / Q610 / Q778.

## Scope
- in: `Iterable<T>.sortedBy` / `sortedByDescending` / `sortedWith` on `Set` (or move them to `Iterable`); `String.replace(Char, Char, ignoreCase = false)`; `replaceFirstChar`; `List<T>.component1()..component5()`; `Double.NaN` / `Float.NaN` (and `POSITIVE_INFINITY` / `NEGATIVE_INFINITY` / `MAX_VALUE` / `MIN_VALUE` if missing); `String.toList()`; `HashMap(initialCapacity)` / `HashSet(initialCapacity)` (capacity as a Go `make` hint or ignored); `String::length` reference if cheap. Re-check every item first (some may exist now).
- out: anything not in Q606 / Q610 / Q778.

## Solution (decided with the owner 2026-12-19)
Kotlin `inline` implementations in the stdlib following the neighbouring functions; one golden for the batch.

## Acceptance criteria
- [ ] golden `stdlib_gaps_q610` exercising each item with Kotlin/JVM-equal output (in the `.out`)
- [ ] dialect.md stdlib lists updated; Q606, Q610, Q778 closed
- [ ] Definition of Done (CLAUDE.md) satisfied
