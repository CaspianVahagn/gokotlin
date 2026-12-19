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
