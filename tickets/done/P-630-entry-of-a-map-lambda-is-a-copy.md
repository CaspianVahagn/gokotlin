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
- [x] Golden with the output of JVM Kotlin, or a diagnostic
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-26
- Summary: the lowering `LiveMapEntries`, before `ReturnableBlocks`, handles every stdlib loop over a map at once: where the body may write the walked map, the reads of the value that follow (of the entry in the lambda and of the loop's `value` in the function: `filter`, `filterValues`, `mapKeys`) are `m[key]`. The rule of `for (e in m)` is shared (`MapWrites`): a write of a map of the same Go type, a program function that `CalleeEffects` does not know to write nothing, a function value, a Go function given a map. `e.toPair()` added.
- Deviations from ticket/spec: none. A lambda that is a value (`m.forEach(action)`) receives the entry of the step, and an entry that is kept (`maxBy`, `associateBy`, a list of entries) holds the value of that moment (ADR-0004, documented).
- Findings: ticket P-631 (`maxBy` of one element calls the selector).
- Golden: `map_entry_lambda_live`.
- Verification: output equal to JVM Kotlin, normal and `--prod`.

## Completion note 2 (review fixes)
- Date: 2026-12-26
- A removed entry reads its last value again: where the body removes a key (or may), the live read is `m.getOrDefault(key, value of the step)`; where it writes and then removes, the value is kept before the removal. A removal alone changes nothing.
- Constructor calls, object initializers, delegated properties and lazy values count as possible writes. The functions of `m.entries` that walk a list of entries by index (`joinToString`, ...) read the map.
- Not live: `m.entries.toList()` / `withIndex()` entries (copies, ADR-0004); `m.remove(k); m[k] = v; e.value` gives `v`.
- Goldens: `map_entry_removed`, `map_entry_list_live`.
