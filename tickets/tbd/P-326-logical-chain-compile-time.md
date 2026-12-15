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
- [ ] a unit test or golden `logical_chain_long` (new) with a 64-operand `||` of range checks and a 200-branch `when (c) { in a..b -> ... }`; compile time asserted < 5 s (or the stage timing of `irDump` / `--timings` shows the lowering linear).
- [ ] generated Go for the chain unchanged in shape (`a || b || ...`, a Go `switch`).
- [ ] goktmark: `util/UtilCjk.kt` can use upstream's form (workaround removable; do it in goktmark afterwards).
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-326, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).
