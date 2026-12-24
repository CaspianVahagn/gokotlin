# P-484 · **Silently wrong.** Stdlib functions accept arguments that Kotlin rejects

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening; owner rule 2026-12-24: fixed before 0.19.0-alpha) |
| Depends on | P-474, P-479 |
| Route | scout |
| Spec | docs/dialect.md; ADR-0059 (where Go has no rule, Kotlin's contract holds) |

## Goal
A stdlib function with an argument outside its contract throws the exception Kotlin throws, or the difference is documented because Go has a rule.

## Evidence (Q1210)
`listOf(1, 2).take(-1)` is `[]`, `"ab".padStart(-1)` is `ab`; Kotlin throws `IllegalArgumentException`. `"a".repeat(-1)` throws a `RuntimeException` instead of an `IllegalArgumentException`.

## Scope
- in: every function of `stdlib/src/kotlin` that takes a count, size, index, step, range or limit (`take`, `takeLast`, `drop`, `dropLast`, `chunked`, `windowed`, `repeat`, `padStart`, `padEnd`, `step`, `split(limit)`, `joinToString(limit)`, `substring`, `slice`, `subList`, `random`, `elementAt`, `first` / `last` / `single` / `max` / `reduce` of empty ones, `toInt(radix)`, `toString(radix)`, `digitToChar`, ...), for lists, arrays, strings and sequences: a table of edge arguments (negative, 0, size, size + 1, empty receiver, reversed bounds), result or exception class in JVM Kotlin and here
- in: fix each difference; a constant argument inside the contract gets no check, a computed one a single short check
- in: the message as Kotlin's where that is free
- out: what `docs/dialect.md` documents as a deliberate difference (byte offsets of strings, ADR-0020); list these rows as such

## Acceptance criteria
- [ ] the table is in the ticket, without an unexplained difference
- [ ] goldens with the output of JVM Kotlin
- [ ] no new check in the generated Go of the five demo projects where the argument is a constant or already checked; differences listed
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
