# P-818 · The nil checks of an exported `tailrec` function run in each round

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.x |
| Depends on | P-807 |
| Route | major |
| Spec | docs/dialect.md ("`tailrec` functions") |

## Goal
`if xs == nil { xs = []int{} }`, the entry code of a function that Go may call, stands before the `for` and not in it: `tailrec fun find(xs: List<Int>, ..)` in a library.

## Scope
- in: only where no tail call can give the parameter a nil slice or map; else the check stays in the loop
- in: other entry code of the function (`varargEntry`, `equalsEntry` in `IrToGo.functionStatements`)

## Acceptance criteria
- [x] The Go of the example `guide/functions-and-lambdas/tailrecFast` of the docs site has the check once, before the loop
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Seen in the docs examples (2026-12-29). No wrong result, a comparison in each round.

## Completion note

- Date: 2026-12-30
- Summary: `functionStatements` in `IrToGo.kt` gives the entry code to the loop (`TailLoop.entry`), which puts each statement before the `for` or at the start of the round. `TailLoop.EntryOnce` decides on the Go of the body: the test for nil moves out when each round gives the parameter itself, another parameter that has the test, or a value that is certainly not nil (a literal, `make`, `append`, a part of such a slice, a local that only gets such values). The entry of an `equals` moves out only when each round compares the same value.
- It stays in the loop for everything else: an element of a Go map, a Go result, a value that Go may write through `ptr(xs)`, the copy of a spread (`f(*xs)`), an empty vararg, a value chosen by an `if`.
- Goldens: new `tailrec_entry` (output from JVM Kotlin 2.5.0, normal and `--prod`) and `tailrec_entry_go` (a nil slice in a Go map, a nil that Go writes).
- Probe: a library with 30 `tailrec` functions, called from Go with nil, empty and full values for 0 to 3 rounds, 576 results: the same with the old and the new compiler. With all tests moved out by hand the probe fails, so it sees the difference.
- Cost: no new code at run time. A benchmark of `find` and of an almost empty loop shows no difference above the noise.
- Verification: `goldenTest` 1296 passed, 0 failed, 0 skipped, no existing golden changed; `:compiler:backend:test` 60, `:compiler:driver:test` 359 (2 skipped, the timing benches); `goldenProdTest` for the two new cases and `tailrec_loop_arguments`.
- Not in this ticket: for `find` no test is needed at all, because every other read of `xs` is harmless; `GoNilReads` counts the parameter that a function gives to itself as not harmless.
- Open for the docs site: the Go of `guide/functions-and-lambdas/tailrecFast` has to be generated again.
