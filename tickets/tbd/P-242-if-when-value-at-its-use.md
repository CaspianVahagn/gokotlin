# P-242 · An `if` / `when` used as a value is built where the value is used: `return` per branch, the real variable per branch

| Field | Value |
|---|---|
| Stage / WP | Readable Go output (owner request 2026-12-12, measured over 399 goldens / 74k lines and genki gen/ 259 files / 100k lines) |
| Depends on | — |
| Route | major |
| Spec | `compiler/backend/.../lower/ExpressionToStatementLowering.kt`, `IrToGo` `when` → `switch` |

## Goal
`return if (c) a else b` is `if c { return a }; return b`, not `var _t1 T; if c { _t1 = a } else { _t1 = b }; return _t1`. `val x = when { ... }` declares `var x T` and assigns it in the branches, not `_t1` and then `x := _t1`.

## Scope
- in: value-position push-down for the consumers `return`, a local `val`/`var` initializer, an assignment to a local, and an expression-bodied function; nested `if`/`when` in branches; a `when` with constant subjects as a Go `switch` with `return` in each case; an exhaustive `when` (sealed/enum) keeps the existing unreachable handling (P-234 `cannotComplete`).
- out: arguments of calls and operands of operators (they keep temps; order of evaluation).

## Acceptance criteria
- [ ] genki's `var _tN ... return _tN` pattern (460) and the goldens' (265) drop to (near) zero; report the counts
- [ ] evaluation order and side effects unchanged (all goldens' `.out` identical); smart casts inside branches still work
- [ ] a golden showing the new shape for return / val / var-assignment / expression body / nested / when-switch
- [ ] Definition of Done (CLAUDE.md) satisfied, in particular item 3 (readable output) and 4 (`//line` mappings stay correct)

## Notes
Measured: `var _t\d+` 1463 in genki, 724 in goldens; most are this pattern.

Golden `.go` files change wholesale: regenerate with `-PupdateGolden`, but every `.out` (program output) must stay byte-identical, which is the behaviour check. `gokt/` (generated launcher) is regenerated with `./gradlew launcherSync`; `launcherCheck` must pass. Report before/after counts of the targeted patterns and total generated lines.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result (incl. before/after counts of the patterns below over tests/golden and genki's gen/)
