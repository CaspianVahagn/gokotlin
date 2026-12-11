# P-232 · An elvis in an `else if` condition loses its temp (Go does not compile); an `if` expression in a `select` case argument is rejected (GK-090, GK-088)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave 2 (genki `docs/gokotlin-findings.md`, verified on master after 0.6.1-alpha, 2026-12-11) |
| Depends on | — |
| Route | major |
| Spec | `compiler/backend` statement hoisting of conditions (the lowering that turns `else if` into `else { if }`), `select` lowering (S5-06, P-99) |

## Goal
Expressions that need setup statements work in an `else if` condition and in the argument of a `select` case function, as they already do in a plain `if` or a `val`.

## Scope
- in: GK-090: `if (t == "a") {...} else if (t == "b" && (cfg["k"] ?: "true") != "false") {...}` generates `if t == "b" && _t != "false"` with **no** declaration of `_t` at all (`go vet`: `undefined: _t`; `gokt build` reports nothing). The setup statements of the second condition must land in the `else { }` block before its `if`, and with `&&`/`||` respect short-circuit (the elvis runs only when `t == "b"`). GK-088: `onAfter((if (left < 1L) 1L else left).milliseconds) { }` inside `select { }` is `unsupported: When (origin IF) in a select block`; case arguments are evaluated before the Go `select`, so hoist them (in source order) before it.
- out: other statement positions with the same bug: if found, add them when the fix is the same code, else a Q row.

## Acceptance criteria
- [ ] golden: elvis, safe call and `when` expression in an `else if` condition, also as the right side of `&&` and `||`; side effects run only when Kotlin evaluates them (print-based golden)
- [ ] golden: `if` / `when` / elvis expressions as arguments of `onAfter`, `onSend`, `onReceive` channel expression; evaluation order = Kotlin's
- [ ] the case-body restriction of S5-06 stays (only the arguments are freed); the diagnostic, where still given, names the argument instead of the select block
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
GK-090 is silently broken Go (`gokt build` green, `go build` red). Verified on master with `/tmp/gkv/b` repro.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: **GK-090** (`compiler/backend/.../lower/ExpressionToStatementLowering.kt`, `branches`): a branch condition that needs statements after an earlier branch is nested in `else { }`; the lowering lowered the condition once, then called itself for the rest of the chain, which lowered the (already rewritten in place) condition a second time, found nothing to hoist and dropped the first statements. The rest of the chain now gets the statements first and the condition as lowered (`lowered` parameter). `&&` / `||` keep their short-circuit (the hoisted `a && (x ?: y)` is `var _t1 bool; if a { ...; _t1 = ... } else { _t1 = false }`). **GK-088**: the lambda of a `select { }` is lowered by `selectCases`: the arguments of the case calls (channel, sent value, `onAfter` / `onDone` / `onTick` argument) are lowered as values, their statements go into one `IrBlock` of the new origin `GoktOrigins.SELECT_ARGS` at the start of the block, in source order; an argument of an earlier case that is not pure is spilled to a temporary before a later argument's statements (Go evaluates the case expressions at the `select`, Kotlin in source order). IrToGo prints that block before the `select` (in the existing `{ ... select }` block of P-99); the case calls stay the only other statements, so S5-06's restriction on the block is unchanged. The temporaries of the arguments go on from the numbers of the enclosing function. The recognition of `select` and its cases moved to `lower/SelectCalls.kt` (shared by the lowering and IrToGo).
- Deviations from ticket/spec (+ ADR link): none. Acceptance 3 ("the diagnostic, where still given, names the argument"): no argument gives a select-block diagnostic any more; what is still reported is a statement of the block that is not a case (`if (first) println(...)` beside the cases: `When (origin IF) in a select block` at that statement, golden `chan_unsupported` `statementBesideArgs`), and an argument that the backend cannot translate is reported by the expression itself at its own position.
- Findings / open questions added to docs/open-questions.md: Q590 (the case bodies of a `select` still number their temporaries from `_t1`, valid Go but can shadow).
- Verification: `./gradlew goldenTest -Pcase=<c>` for `else_if_hoisted_condition`, `select_hoisted_args` (new, print-based order checks), `chan_unsupported` (new negative function, `.err` updated) and the existing `chan_select`, `select_jumps`, `concurrent_select`, `concurrent_group`, `concurrent_named_imports`, `concurrent_coroutine_interop`, `ctx_http`, `expr_if`, `expr_order`, `when_basic` and the other else-if / try / loop cases (all PASS); `./gradlew :compiler:backend:test` PASS.
