# P-621 · `count()`, `any()`, `none()` of a map and `for (e in map)`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib), 0.20.0-alpha |
| Depends on | P-506 |
| Route | scout |
| Spec | docs/dialect.md, ADR-0064 |

## Goal
The functions of a `Map` without a predicate, and a loop over its entries without destructuring, compile.

## Evidence (reproduced with master ccdba589, 2026-12-25)
- `mapOf("a" to 1).count()` / `any()` / `none()`: `No value passed for parameter 'predicate'`. The same for a `LinkedHashMap`.
- `for (e in mapOf("a" to 1)) println(e.key)`: a diagnostic that says to write `for ((k, v) in map)`. `m.forEach { e -> }` and `m.map { it.key }` work.

## Scope
- in: `count()`, `any()`, `none()` with the receiver `MapLike`, so for `Map` and `LinkedHashMap` with one body
- in: `for (e in m)` and `for (e in m.entries)`, the reads of `e.key` / `e.value` as the loop variables, an entry object only where `e` leaves the loop

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin, with an empty map
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
