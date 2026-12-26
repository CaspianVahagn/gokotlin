# P-630 · The `Map.Entry` of a lambda is a copy: `it.value` does not follow a write of its key

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib), 0.20.0-alpha |
| Depends on | P-621 |
| Route | scout |
| Spec | docs/dialect.md, ADR-0004 |

## Goal
The value of an entry that a lambda of a map receives is the one Kotlin reads after a write in the lambda.

## Evidence (reproduced in lane C, 2026-12-26; found by P-621)
`forEach` is `for ((key, value) in this) action(mapEntry(key, value))`. After `m.forEach { e -> m[e.key] = e.value + 1; println(e.value) }` Kotlin prints `2`, gokotlin `1`. The same for `onEach`, `any { }` and the other lambdas. P-621 reads the map again in `for (e in m)` (`ForLoopsLowering.readsAfterWrite`).

## Scope
- in: the lambdas of a map that receive an entry
- out: an entry that is kept after the loop or lambda (a copy, ADR-0004)

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin, or a diagnostic
- [ ] Definition of Done (CLAUDE.md) satisfied
