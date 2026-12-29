# P-839 · Sort by keys that are computed once (measure first)

| Field | Value |
|---|---|
| Stage / WP | S9, 0.23.0 |
| Depends on | - |
| Route | major |
| Spec | stdlib `sortedBy`, `sortBy`, `compareBy`; docs/dialect.md (sorting) |

## Goal
Know whether `sortedBy { it.lowercase() }` gets faster when each key is computed once, and for which selectors; then build it for those, or close the ticket with the numbers.

Today the selector runs twice for each comparison: 6 times for 3 elements, 60 for 10, 1944 for 100, 27,096 for 1000 (0.22.1-alpha).

## Scope
- in: measure `sortedBy` with a plain property, a computed `Int`, `lowercase()`, a call that allocates, and a `Double`, for 10, 100, 1000 and 100,000 elements: today's form against a slice of keys (or of key and element) that is sorted stably; time and allocations
- in: a rule the compiler can decide without a guess: a selector that is a read of a field stays as it is; which calls count as expensive
- in: `sortedByDescending`, `sortBy`, `sortByDescending`; `compareBy` only if the rule fits a comparator that is stored
- in: the order of side effects and of an exception in the selector: with keys first, all calls run before the first comparison, in list order
- out: the number of calls of the JVM (won't fix, Q1494)

## Acceptance criteria
- [ ] Table with the measurements in the ticket, from an idle machine; no common form slower than 1.05
- [ ] A recommendation; a change of the generated Go only after the owner has seen the numbers
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
