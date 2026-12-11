# P-234 · `return` inside `while (true)` inside `try`/`finally`: Go "missing return" (GK-079)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave 2 (genki `docs/gokotlin-findings.md`, verified on master after 0.6.1-alpha, 2026-12-11) |
| Depends on | — |
| Route | major |
| Spec | the try/finally lowering (closure + `_tN` return flag), `compiler/backend` codegen of function bodies |

## Goal
A function whose Kotlin body ends in a construct that does not complete normally (here a `try { while (true) { if (c) return x } } finally { }`) generates Go that compiles.

## Scope
- in: the epilogue after the try/finally closure (`if _t4 { return _t5 }`): when the Kotlin body cannot complete normally, end the Go function with `panic("unreachable")` (or an equivalent terminating statement). Check the other places where a closure wraps a body that Kotlin knows does not complete (`try`/`catch` without `finally`, `use { }`, `synchronized`, `when` with all branches returning inside a try).
- out: running `go vet` from `gokt build` (separate tooling idea).

## Acceptance criteria
- [ ] golden: the GK-079 shape (`fun f(n: Int): Int { var i = 0; try { while (true) { if (i >= n) return i; i++ } } finally { println("fin") } }`) compiles, prints `fin` once and returns the value
- [ ] no `panic("unreachable")` in functions whose Go body already terminates (no dead code from the lowering, DoD 3)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Verified on master: `go vet` reports `Main.kt:10:1: missing return`, `gokt build` reports nothing.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
