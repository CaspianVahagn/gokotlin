# P-807 · `tailrec` functions are loops in Go

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-514 |
| Route | major |
| Spec | docs/dialect.md, `compiler/ir/backend.common` (`TailrecLowering`) |

## Goal
A `tailrec fun` needs constant stack, as Kotlin promises. Today it is an ordinary recursive Go function.

## Scope
- in: a depth of 50 million ends in Go's fatal stack overflow, which no `catch` sees; the JVM prints the result (20 million works)
- in: first look at Kotlin's own `TailrecLowering`; default arguments, a changed receiver (`next.last()`), local functions, parameters captured by a lambda (each round needs its own variable)
- in: a function where Kotlin warns about a call that is no tail call keeps that call recursive
- in: readable Go: `for { ... }` with the parameter names of the source, correct `//line` lines

## Deliverables
- `compiler/backend`; goldens; `docs/dialect.md` and the docs site

## Acceptance criteria
- [x] A depth of 50 million gives the result of the JVM, normal and `--prod`
- [x] A lambda that captures a parameter sees the value of its own round
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by the compiler part of P-514 (2026-12-29); the same with 0.21.0-alpha.

## Completion note
- Date: 2026-12-29
- Summary: `TailCallMarks` (second pass) marks the calls that Kotlin's `collectTailRecursionCalls` finds. They stay calls for all other passes, so arguments, defaults and conversions are those of any call. `codegen/TailLoop.kt` writes the body as `for { ... }` and each marked call as one assignment of the parameters (`n, acc = n-1, acc+n`). A parameter that a closure, object or goroutine keeps, or whose address is taken, is a new variable in each round (`_t1 := n; for { n := _t1; ... }`). `SequenceScopeLowering` keeps a marked tail call of a `SequenceScope` function one.
- Kotlin's `TailrecLowering` is not used: it copies every parameter into two more variables and puts the loop into the IR before the other passes, which makes the Go hard to read.
- Deviations: (1) `next.last()` as a **member** stays a call. Kotlin does not count a call on another dispatch receiver as a tail call: it warns, and the JVM recurses too. The same as an extension is a loop. (2) A tail call with other type arguments than the function's own (`flip(b, a, n - 1)`) stays a call, with a new warning; a Go variable has one type. The JVM loops there, so a great depth still ends in Go's stack overflow.
- Cost: programs of numbers are faster (2.5 to 4.7 times for four of the measured functions). A tail call that passes a new lambda, object or `Int?` allocates in each round, which the calls did not at a small depth: 2.4 times slower for a lambda at depth 50, 5 to 7 times for `Int?` or a `Pair` at depth 100; faster than the calls at a depth of a million.
- Goldens: new `tailrec_loop`, `_arguments`, `_closures`, `_types`, `_go`, `_library`. Changed: `tailrec_warnings`, `null_function_any_sites`, `sequence_builder_places` (each has a tailrec function that is a loop now).
- Findings: none added.
- Verification: `goldenTest` 1212 passed, 0 failed, 0 skipped; unit tests of backend, driver and frontend-bridge and `checkStdlib` green; `goldenProdTest` for the nine cases above; the programs of the goldens `tailrec_loop`, `_arguments`, `_closures`, `_types` and three more probe programs print the same as JVM Kotlin 2.5.0, normal and `--prod`. Not run: full `goldenProdTest`, `e2eTest`, `launcherCheck`, sample projects (the full gate is run by the sentinel).
- Open for the Definition of Done: the docs site (`../gokotlinDocs`), text is in the report.
