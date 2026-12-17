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
