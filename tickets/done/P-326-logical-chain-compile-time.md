# P-326 · Compile time exponential in the length of a `||` / `&&` chain and of a `when` with many range conditions (MK-03)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark findings, index P-324) |
| Depends on | — |
| Route | major (lowering performance) |
| Spec | docs/research/ (compiler cost), ADR-0045 |

## Goal
A chain of N `c in a..b ||` terms compiles in time linear in N; upstream goldmark's 29-term `||` and 173-condition `switch` compile in seconds.

## Scope
- in: measured in goktmark: 18 operands 3 s, 22: 14 s, 26: > 50 s; 29 operands / a 173-branch `when` did not finish in 15 min. jstack: `FunctionLowering.hasHoist` / `isLogical` (recursive re-walk of the operand tree per level, memoise or compute bottom-up).
- out: other compile-cost work (P-198 split).

## Acceptance criteria
- [x] a unit test or golden `logical_chain_long` (new) with a 64-operand `||` of range checks and a 200-branch `when (c) { in a..b -> ... }`; compile time asserted < 5 s (or the stage timing of `irDump` / `--timings` shows the lowering linear).
- [x] generated Go for the chain unchanged in shape (`a || b || ...`, a Go `switch`).
- [x] goktmark: `util/UtilCjk.kt` can use upstream's form (workaround removable; do it in goktmark afterwards). (shown by a scratch case; the goktmark edit itself is the follow-up the Notes describe)
- [x] Definition of Done (CLAUDE.md) satisfied (no user-visible behaviour change besides compile time: no docs edits; release note in CHANGELOG `Unreleased / Fixed`).

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-326, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).

## Completion note
- Date: 2026-12-15
- Summary: the cause was in `ExpressionToStatementLowering.FunctionLowering`. `hasHoist`'s visitor asked `isLogical(w)` at every `&&` / `||`, which runs `hasHoist` on every operand, and then walked the operands again with the same visitor: twice the work per level of a left-nested chain, 2^n for n operands (the ranges' own `&&` doubled once more). `hasHoist` now just visits the operands of a `&&` / `||` (a logical `when` needs statements exactly when one of its operands does, which is what that visit finds: the same answer, one walk). `hasWork` asked `isLogical` (now linear) at every level as well, n walks of the chain; it now counts the `&&` / `||` that `isLogical` accepted and does not ask again inside one (`hasHoist` walked all of it without stopping, so every `&&` / `||` inside is logical too). Both predicates return what they returned before on every tree, so the lowering takes the same decisions: the Go is byte-identical. The `when` path was not exponential itself (a `when` with a subject is one flat `IrWhen`, comma conditions come from the frontend as a balanced `||` tree): goldmark's `EastAsianWidth` hung because each branch condition there is a long left-nested `||`.
- Timing (wall time of `Driver.compile` in a warm JVM, frontend and gofmt included; `GOKT_CHAIN_BENCH=<sizes> ./gradlew :compiler:driver:test --rerun --tests '*LogicalChainTimingBench*' -i`):

  | shape | n | before | after |
  |---|---|---|---|
  | `\|\|` of range checks | 14 / 18 / 20 / 22 / 24 | 2.1 s / 1.8 s / 4.3 s / 8.9-9.3 s / 34.6 s | 1.8 s / 1.2 s / - / 1.0 s / - |
  | `\|\|` of range checks | 26 / 64 / 200 / 400 | (goktmark: > 50 s at 26) | 0.8 s / 0.8 s / 0.8 s / 1.3 s |
  | `&&` of negated ranges | 14 / 18 / 22 | 0.9 s / 1.3 s / 10.7 s | 0.7 s / 0.7 s / 0.6 s (200: 0.6 s) |
  | `\|\|` whose last operand needs statements | 14 / 18 / 22 | 0.8 s / 4.5 s / 43.6 s | 0.6 s / 0.5 s / 0.5 s (200: 0.5 s) |
  | subjectless `when`, one branch a `\|\|` | 14 / 18 / 22 | 0.5 s / 0.8 s / 4.7 s | 0.5 s / 0.5 s / 0.5 s (200: 0.8 s) |
  | `\|\|` of calls | 14 / 18 / 22 | 1.0 s / 1.0 s / 2.4 s | 0.6 s each (200: 0.6 s) |
  | `when (r)` of `in a..b` branches, comma conditions | 22 | 0.5 s (not exponential) | 0.5 s (200: 0.5 s) |
  | `else if` chain as a value (not logical) | 14 / 22 / 64 / 200 | - | 2.6 s (first) / 1.5 s / 1.3 s / 1.1 s |

  The mixed shape (operands with inlined lambdas, elvis, calls; three chains per function) is 0.8 s at 64, 1.7 s at 200, 4-5 s at 400: the growth there is in the Kotlin frontend's data-flow analysis (`LogicSystem.joinFlow`, jstack), not in gokotlin; at about 800 operands the frontend itself overflows the stack.
- Equivalence: the bench sources (12 shapes: `||`, `&&`, calls, a hoisting last operand, `when` with ranges, comma conditions, subjectless `when`, `while` condition, constant `switch`, mixed operands as a return value / argument / `if` condition / `val`, an `else if` chain as a value with a branch that needs statements) at n = 1, 2, 3, 5, 12 compiled with the old and the new lowering: all 60 `.go` files byte-identical (`GOKT_CHAIN_BENCH_OUT=<dir>`).
- goktmark: a scratch golden with goldmark's `EastAsianWidth` as upstream has it (228 conditions in 5 branches, 173 in one `||`; also as `when (r.code)` with comma conditions) and a 29-operand `||` of `unicode.Is(..)` compiled, ran and matched Go's results; compile + go build + run 10 s; removed afterwards. The workaround in goktmark (`util/UtilCjk.kt`, README row MK-03) is to be removed there per the Notes.
- Deviations from ticket/spec (+ ADR link): the time-bound test is a driver test (`LogicalChainCompileTimeTest`, it needs the frontend to build IR), not a backend unit test. The 200-branch `when (c) { in a..b -> }` is an `if` / `return` chain in Go, as before the fix (WhenLowering makes a Go `switch` only of constant conditions; a `when` of constants, also in the golden, is one): "unchanged in shape" holds, a `switch` for ranges would be a new feature.
- Findings / open questions added to docs/open-questions.md: none (see the major report for noticed items).
- Verification: `./gradlew :compiler:backend:test` PASS; `:compiler:driver:test --tests '*LogicalChainCompileTimeTest*' --tests '*ExpressionLoweringTest*'` PASS (the time-bound test fails on the old lowering: `or` with 64 operands exceeds 5 s); goldens `logical_chain_long` (new; output checked against an independent computation) PASS, and `else_if_hoisted_condition`, `when_exhaustive_smartcast`, `when_subjectless`, `when_basic`, `expr_when`, `expr_if`, `expr_order`, `do_while_continue`, `nullable_temps`, `primitives`, `smart_casts_p13`, `readable_val_if_when`, `nothing_when_branch`, `inline_constant_conditions`, `generic_map_lookup_elvis`, `nullability`, `nullable_collections`, `map_custom_equals`, `exception_subclass_trace`, `template_var_switch_edges` PASS (Go unchanged). Full gate left to the sentinel.
