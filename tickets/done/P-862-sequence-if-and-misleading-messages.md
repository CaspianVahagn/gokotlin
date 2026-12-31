# P-862 · `if` with two sequences, and misleading messages of `flatMap` and ranges

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.5 |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md |

## Goal
One internal error goes, and four messages say what is wrong.

## Scope
- in: internal error: `val y = if (n > 0) sequenceOf(null) else sequenceOf(1)`: "cannot use x (variable of interface type any) as *int value" (see also P-857)
- in: `listOf(1, 2).flatMap { it..it + 1 }` is refused with three follow-on messages ("for loop without an iterator", twice "name '<iterator>' is not a valid Go identifier"); if it cannot compile, one message with a way out
- in: `for (i in 1..error("x"))`: "for loop over a range of Int with a bound of another type"
- in: `object O { val q: Int = throw IllegalStateException() }`: `go vet` reports "unreachable code"
- in: an empty `select<Int> { }` gets a message about a `return`

## Acceptance criteria
- [x] Each program above in a golden, compared with the JVM where it is valid there
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-835 and P-836 (2026-12-30), older than that work.

## Completion note

- Date: 2026-12-31
- **`if` with two sequences.** The null of a `Nothing?` is an `any` in Go; `convertGo` makes the nil or the zero value of the expected Go type of it.
- **`flatMap { it..it + 1 }` compiles.** `ForLoopsLowering` looks through the block of the inlined lambda and finds the range, so it is a counting loop. A range in a branch, from a `val` or in the lambda of a `Sequence` is refused with one message for each range.
- **`1..error("x")` compiles.** A bound of the type `Nothing`: the bounds are evaluated in order and there is no loop. `for (x: Any in 1..3)` compiles too.
- **`val q: Int = throw ..`.** The constructor ends at a statement that cannot complete (`ClassCodegen.statements`, `endConstructor`).
- **Empty `select`.** One message at the `select`. After `val x = select<Int> { }` the later errors of the same function show only in the next build.
- Goldens: `sequence_branches_wider`, `range_from_lambda`, `range_wider_element`, `range_bound_throws`, `init_throws` (`.out` from JVM Kotlin 2.5.0), `range_from_lambda_unsupported`, `select_empty_unsupported` (no JVM form). `range_iterable_any_unsupported` expected a message for a program that works now; it is `range_iterable_any`, its `.out` is written by hand.
- Findings, reported for tickets: a top-level or companion property whose initializer never completes is refused or an internal error.
- Deviations: none.
- Verification: on the final code of P-857, P-862 and P-859 together: `:compiler:backend:test` 60 and `:compiler:driver:test` 361 (2 skipped), 0 failed; `:stdlib:checkStdlib` green; `goldenTest` 1333 passed, 2 failed, 0 skipped. The two are `unit_type_argument_lists` and `unit_type_argument_lists_way_out`, whose Go changed on purpose (P-859); written again and run alone they pass, the full run was not repeated. The new goldens and these two also with `--prod`. Not run: the full `goldenProdTest`, `compareJvm`, `e2eTest`, the showcase projects.
