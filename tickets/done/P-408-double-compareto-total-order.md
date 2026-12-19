# P-408 · `a.compareTo(b) > 0` of `Double` / `Float` is an IEEE comparison, not Kotlin's total order

| Field | Value |
|---|---|
| Stage / WP | S9 hardening (before beta: silently wrong; found in P-402) |
| Depends on | — |
| Route | major |
| Spec | Q205 (bare `compareTo` is `rt.Compare`); `IrToGo.kt` around the `Operators.compare` shortcut (~line 6933) |

## Goal
An explicit `a.compareTo(b) <op> 0` (`>`, `<`, `>=`, `<=`, `==`, `!=`) on `Double` / `Float` follows `Double.compareTo` (NaN greatest and equal to itself, -0.0 < 0.0), as a bare `a.compareTo(b)` already does; the comparison operators `a < b` stay IEEE (as in Kotlin).

## Acceptance criteria
- [ ] golden: `Double.NaN.compareTo(1.0) > 0` true, `1.0.compareTo(Double.NaN) < 0` true, `Double.NaN.compareTo(Double.NaN) == 0` true, `(-0.0).compareTo(0.0) < 0` true, `Float` the same; `Double.NaN > 1.0` false (operator stays IEEE); integer `compareTo` unchanged Go (no `rt.Compare` noise)
- [ ] the P-402 workaround (`val order = key.compareTo(bestKey)` in `stdlib/src/kotlin/collections/Aggregates.kt`) may be simplified back afterwards
- [ ] Definition of Done (CLAUDE.md) satisfied; CHANGELOG `### Fixed`

## Completion note
- Date: 2026-12-19
- Summary: fir2ir writes the operator `a > b` of `Char`, mixed or unsigned operands as `greater(a.compareTo(b), 0)` with the comparison origin (`GT`) on the `compareTo` call, an explicit `a.compareTo(b) > 0` with none (two `Double`s with an operator are `greater(a, b)` directly). `IrToGo.operator` now passes `imports` to `Operators.compare` when the `compareTo` call has no comparison origin (`COMPARISON_ORIGINS`), and `Operators.compare` then writes `rt.Compare(a, b) <op> 0` where the operands meet in `Double` / `Float` (the bare `compareTo` form, `float64(...)` for a `Float`); integers, `Char`, `String` and the operators keep `a <op> b`. An inlined `T : Comparable<T>` body (`key < bestKey` with `K` = `Double`) keeps the origin of its operator and stays IEEE as before. The P-402 workaround in `stdlib/src/kotlin/collections/Aggregates.kt` (`val order = key.compareTo(bestKey)` in the 8 `Double` / `Float` `minBy` / `maxBy` / `OrNull` overloads) is `if (key.compareTo(bestKey) > 0)` again; `nan_ordering_list.go` lost its `order` temporaries, same output.
- Deviations from ticket/spec (+ ADR link): the golden writes NaN as `0.0 / 0.0` (`Double.NaN` / `Float.NaN` are not in the dialect stdlib: `Unresolved reference 'NaN'`).
- Findings / open questions added to docs/open-questions.md: none
- Verification: `./gradlew goldenTest -Pcase=double_compareto_total_order` -> pass (`.out` checked by hand: compareTo total order for all six operators, Double and Float, mixed `Double`/`Int` and `Float`/`Double`; operators IEEE; `ints` stays `a > b`); `./gradlew goldenTest -Pcase=nan_ordering_list` -> pass after regenerating its `.go`; the 97 goldens listed in P-405 -> stdout pass, no other `.go` change from this ticket; `./gradlew :compiler:backend:test` -> pass
