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
- [x] Golden with the output of JVM Kotlin, with an empty map
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

- Date: 2026-12-26
- Summary: `count()` / `any()` / `none()` are bodies over `MapLike` (`len(m)`). `for (e in m)` is the entries loop of `ForLoopsLowering`: `e.key` / `e.value` are the variables of the `range`, `e` as a whole is an `rt.Entry` literal. A read of the value (or of `e` as a whole) that may follow a write of a map in the body, or a call of a function of the program, reads the map again (`m[key]`).
- Deviations from ticket/spec: none. A kept entry is a copy (ADR-0004), so a later write does not change it (documented in docs/dialect.md); `e.setValue` stays a diagnostic. The functions without a predicate do not exist for a Go map type (`url.Values`), as before; loops over it work.
- Limits: the `e` of `m.forEach { e -> }` and of the other lambdas is the copy of the step (older than this ticket).
- Golden: `linked_map_entry_loop`.
- Verification: output equal to JVM Kotlin, normal and `--prod`; a probe of `pem.Block.Headers` and `url.Values` builds and passes `go vet`.
