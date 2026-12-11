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
- Date: 2026-12-11
- Summary: `cannotComplete` (`compiler/backend/.../lower/LowerUtil.kt`) also holds for a `while (true)` / `do { } while (true)` that no `break` of its own leaves (Go's bare `for {}` without a `break` is a terminating statement as well). So a `try` whose body (and every catch) ends in such a loop is a `try` that cannot complete: the jump after the try closure is unconditional (`return _t1`, `break` / `continue` of an outer loop), or `panic(rt.Unreachable())` when only an exception leaves it, and Go sees the end of the function. The same predicate drives the expression lowering (statements after such a loop are dropped; Kotlin reports them as unreachable and Go's vet would too) and the do-once loop of an inlined block (no trailing `break` after it). Sibling constructs checked: `try`/`catch` without `finally`, a catch that completes (the function goes on, the jump stays conditional), a loop left by `break` (completes), a `break` / `continue` of an outer loop from the infinite loop, nested `try`, `use { }` (stdlib try/catch/finally, inlined), a `when` / `if` whose branches all return (already `Nothing`-typed: nothing added, no `panic`), `deadAfterLoop` without a try. `synchronized` is not in the stdlib; `withLock` is the same inlined `try`/`finally`.
- Deviations from ticket/spec (+ ADR link): none. Golden `flow` changes: the producer `flow { try { while (true) { emit(i) } } finally { } ; println("unreachable") }` loses the dead `println` and, like any `try` that only an exception leaves, gets `panic(rt.Unreachable())` after the closure (the existing rule of S4-02; it is written in a func literal without results too, where Go would not need it).
- Findings / open questions added to docs/open-questions.md: none.
- Verification: `./gradlew goldenTest -Pcase=<c>` for `try_finally_infinite_loop` (new) and 49 existing cases with `while (true)`, `do {`, `finally`, `return@`, `use {`, `withLock`, `select {`, `else if` (all PASS, `flow` after `-PupdateGolden`, diff reviewed); `./gradlew :compiler:backend:test` PASS; `./gradlew launcherSync` leaves `gokt/` unchanged.
