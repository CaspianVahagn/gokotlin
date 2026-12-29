# P-820 · `for (i in a..b)` with an own `rangeTo` that returns `IntRange`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.x |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (ranges) |

## Goal
`operator fun Day.rangeTo(o: Day): IntRange` is usable in a `for`: today it is refused with a message about `for` loops.

## Acceptance criteria
- [x] `for (i in a..b)` with such an operator runs as on the JVM (golden), or the message names the way out: `val r = a..b; for (i in r)`, if that works
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-810 with a contextual operator; it has nothing to do with contexts.

## Completion note
2026-12-29. The message names a way out; the loop itself stays refused.

- **Cause.** Not the operator: no function or property can give a range, because a range is no Go value (ADR-0021 and "Ranges" in `docs/dialect.md`). The declaration `fun rangeTo(..): IntRange` is refused too, but the error of the loop comes first and said that `for` supports ranges `a..b`, which is what the user had written.
- **The way out of the ticket does not work:** `val r = a..b; for (i in r)` is refused for the same reason. What works, both run on the JVM and here: the operator returns a `List<Int>`, `(n..o.n).toList()`, or the loop has the two bounds, `for (i in a.n..b.n)`.
- The new message covers operators, named functions and properties, with extension or context, in a `val`, and under `step` and `reversed()` (`ForLoopsLowering.returnedRange`).
- Goldens: `range_own_operator_list` (output of JVM Kotlin 2.5.0), `range_returned_for_unsupported`. One existing `.err` changed, `range_parameter_collection_unsupported`: `r.toList()` of a property `r: IntRange` got the general message and has the new one for a property now.

Verification of P-826, P-827 and P-820 together: 
- `goldenTest`: 1257 passed, 1 failed, 0 skipped. The failure was the changed message of `range_parameter_collection_unsupported`; with its new `.err` the case passes alone. Only comments changed in the compiler after this run.
- `goldenProdTest`: 1243 passed, 0 failed, 15 skipped (cases without a prod form).
- `:compiler:backend:test` 53, `:compiler:driver:test` 358 (2 skipped), `:compiler:frontend-bridge:test` 98, 0 failed.
- `e2eTest`: 49 passed, 0 failed. `:cli:test --tests '*CliTest*'`: 45 tests, 0 failed, 0 skipped.
- Not run: `launcherCheck`, the Gradle plugin tests, the showcase, `leakTest`, benchmarks. Docs site: text handed to the coordinator.
