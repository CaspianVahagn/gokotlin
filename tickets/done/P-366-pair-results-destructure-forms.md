# P-366 · Destructuring a Pair result through `var` or an `if` / `when` reads the Go results (goktmark MK-37)

| Field | Value |
|---|---|
| Stage / WP | post-POC (P-349 follow-up) |
| Depends on | P-349 |
| Route | major (backend: `PairResults.kt`, `GoMultiResultLowering`) |
| Spec | ADR-0055 §2 (phase 3) |

## Goal
`var (a, b) = f()` and `val (a, b) = if (c) f() else g()` (also `when`) of P-349 functions are `a, b := F()` / `var a, b int; if c { a, b = F() } else { a, b = G() }`, without `rt.MakePair`.

## Scope
- in: `var` destructuring, branch expressions whose every branch is a P-349 call or a `Pair(...)` / `to` literal.
- the twin of a Kotlin override of a Go method returning a Go tuple (`readRune()` of `io.RuneReader`: `ReadRune_` returns `*rt.Pair`): decide and document (Q row) whether the twin gets Go results.
- out: `@Throws` (P-363).

## Acceptance criteria
- [ ] golden `pair_results_destructure_forms` with `.escape` pins (`!Pair[`) for the forms above; output unchanged.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Found by goktmark GM-09 (MK-37, 4 workaround sites; repro in goktmark `docs/handoff/GM-09.md`). Output was correct; the pair is made on the stack (allocs/op unchanged).

## Completion note (2026-12-17)

Done (started by a first agent, finished after a resume in the same tree copy).

- Summary: `GoMultiResultLowering` takes `var (a, b) = f()` through the P-349 group (`a, b := F()`; a component of the `rt.Opt` form, P-348, keeps the pair, which also fixes `val (s, n) = f()` of `Pair<Segment?, Int>`), and groups `val`/`var (a, b) = if / when` whose branch values are calls with pair results, `Pair(...)` / `to` / `Triple(...)` literals or (nullable) `null`, at least one a call, as `GO_MULTI_BRANCHES` (new origin). `IrToGo.pairBranches` declares the components first (`var a, b int`, one `var` per Go type, plus the `ok` flag / niche temporary for an elvis that jumps), each store becomes `a, b = F()` / `a, b = x, y` / `a, b, _t1 = "", 0, false` (`pairAssign`), the elvis test follows the `when`. `PairResults.Form` / `formOf` give the form of a pair type; goast `VarStmt.more` prints `var a, b int` (GoTidy and ScopeClashes know it).
- Names: since Go declares the components before the `if` / `when`, the pair is kept when a condition, the `when` subject, a branch or the elvis jump reads a variable of a component's name, or a branch declares one. The resume added the elvis-jump check, which also guards P-349's `val (k, v) = f() ?: return k` (it read the new component: `k, v, _t1 := Entry(l); if !_t1 { return k }`, a silent miscompile of 0.11.0 whenever the outer `k` is used elsewhere; CHANGELOG Fixed).
- Twin of a Go method with a Go tuple (`ReadRune_`): decided in Q868 (it is to get Go results), follow-up ticket P-375 filed with the probed current Go.
- Goldens: `pair_results_destructure_forms` (with `.escape`: `!Pair[int64,int64]`, `!Triple[int64,int64,int64]`, `!Pair[int64,int16]` and their `go.shape` forms) and `pair_results_destructure_scopes` (resume: conditions, subjects, elvis jumps of a component's name, parameters of a component's name, loops with captures, jumps in branches, smart casts, nullable Triple, lambda). Both `.out` files are the stdout of the same sources compiled with kotlinc 2.4.21 (embeddable) and run on the JVM (the multi-field `value class Segment` as a `data class` there; the JVM has no multi-field value classes), compared byte for byte.
- Deviations: none from the ticket. Output unchanged everywhere (the goldens' `.out`); readability of `return g()` into an `ok` form through a temporary pair noted as Q869.
- Findings: Q868 (decision, P-375), Q869.
- Verification: `goldenTest -Pcase=` `pair_results_destructure_forms`, `pair_results_destructure_scopes`, `pair_results`, `pair_results_call_sites`, `pair_results_unsupported`, `pair_results_throws`, `destructuring`, `inline_pair_destructure` pass; `:compiler:goast:test :compiler:backend:test` pass; `launcherSync` leaves `gokt/` unchanged. Full gate by the sentinel.
