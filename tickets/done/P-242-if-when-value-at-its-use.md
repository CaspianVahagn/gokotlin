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

## Completion note
- Date: 2026-12-12
- Summary: `ExpressionToStatementLowering` (backend `lower/`) pushes a branching value to where it is used instead of a result temporary. A `Sink` is either `Store(variable, fresh)` or `Ret(return)`, and `into()` hands each branch's value to it. This covers:
  - `return if/when` (`pushesReturn`): `if c { return a }; return b`; a `when` on constants is a `switch` with `return` per case; a sealed `when` is a type switch with `return` per case and the existing `default: panic(rt.Unreachable())`.
  - a `val`/`var` initializer: the P-141 path, now also for branches that jump.
  - an assignment to a local (`IrSetValue`): `x = if (c) a else b` assigns `x` per branch; `best = if (x > best) x else best` drops the empty `else`.
  - expression bodies (they are a `return`) and nested `if`/`when`.
  - a chain whose branches all jump is split into `if a { return }; ...` with no `else` after a jump (`branches`/`chainOf`). Flattening an `else` block into the outer scope only happens when every name it declares is unique in the function (`DeclaredNames`, `flattenable`): GoNames gives one Kotlin name one Go name, so two `y` would clash.
  - `f(s ?: return)`: the jumping branches are a statement and the value is the `else`'s, cast to the `when`'s type.
  - A temporary is kept for: a `return` of a `when` without `else` that is not the function's last statement, a `try` whose `catch`/`finally` could read the variable's old value (`Store(fresh = false)`), a `Unit` tail, logical `&&`/`||` `when`s, and call arguments and operator operands (scope out).
- Deviations from ticket/spec (+ ADR link): none. The "no `else` after a jump" part of P-243 landed here, because it is the same branch walk.
- Findings / open questions added to docs/open-questions.md: none.
- Verification:
  - `./gradlew goldenTest -PupdateGolden`: 470 passed, 0 failed; no `.out` changed (`git diff --name-only -- 'tests/**/*.out'` empty).
  - `:compiler:backend:test`: green. `launcherSync` + `launcherCheck`: OK. launcherCheck caught a receiver `(x ?: return null).replace(..)` that the goldens missed; it is now covered in golden `value_at_use` (`shout`, `twice`).
  - New golden `value_at_use`: return, val, var assignment, expression body, nested, switch, sealed type switch, smart casts, evaluation order, same-name locals, `try`, `Unit` tail.
  - Counts over the 399 previous golden files (value_at_use excluded), measured with the owner's script:

    | Measure | Before | After |
    |---|---|---|
    | `var _tN` | 724 | 501 |
    | `return _tN` | 278 | 61 |
    | `_tN = nil` | 240 | 198 |
    | else after a jump | 16 | 0 |
    | lines | 73768 | 72882 |
    | non-`//line` lines | 51333 | 50799 |

    The `return _tN` left are `try` closures (P-246), the result of inlined returnable blocks with loops, copies of a local (P-243) and `Unit` tails.
