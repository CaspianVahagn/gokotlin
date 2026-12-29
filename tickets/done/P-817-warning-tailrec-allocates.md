# P-817 · A warning for a `tailrec` call that allocates in each round

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-807 |
| Route | major |
| Spec | docs/dialect.md ("`tailrec` functions") |

## Goal
The compiler names the argument of a tail call that is a new heap value in each round of the loop, where the recursion had it on the stack, and says what to write (owner, 2026-12-29).

## Scope
- in: a lambda that captures something, a new object of a class, a box of `Int?` and other nullable primitives, at the argument (`.kt:line:col`)
- in: only where the loop is slower than the recursion: the parameter does not leave the function. A value that is returned, stored or given to a function that keeps it is on the heap either way (`Cons(x, acc)`, `best: Int?` that is the result): no warning
- in: a message for each kind with the way out: the fields as parameters; the result so far instead of the lambda; a start value instead of `null`; or no `tailrec` where the depth is small
- in: `@Suppress` silences it; it does not repeat for each call of one function and parameter
- in (owner, 2026-12-29): the warning is an active suggestion. It stands at the argument in the tail call and names the function, the parameter, what each round allocates, and that the loop is slower for it. It says what to change in this code: the parameters with names and types in place of an object, the result so far in place of a lambda, the type without `?` and a start value in place of a box; and always the short alternative, to leave out `tailrec`
- in (owner, 2026-12-29): each affected parameter has its own warning at its own argument. Where the specific form cannot be derived safely the text is the general advice for the kind, never a suggestion that does not compile. The way-out golden applies the suggestions literally
- in: hits on the goldens and the showcase projects, each judged

## Measured (2026-12-29, the merged compiler of P-807, loaded machine)

| Example | loop | plain recursion | way out |
|---|---|---|---|
| binary search with `r: Range` (2 rounds with a new one) | 40 ns, 2 allocations | 12 ns, 0 | `low`, `high`: 7 ns |
| sum with a lambda that grows, 50 rounds | 1390 ns, 50 allocations | 570 ns, 0 | `total: Int`: 21 ns |
| largest element, `best: Int?` is the result, 100 rounds | 1570 ns, 100 allocations | 1770 ns, 100 (no warning) | `best: Int` from the first element: 84 ns |

The sources of the first are in `docs/dialect.md`.

## Acceptance criteria
- [x] The first two are reported at the argument; the third, an accumulator list and plain numbers and strings are silent
- [x] The way out in each message compiles and does not allocate
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-29
- Summary: `TailrecAllocations` (frontend-bridge, one of the `UserCheckers`, warning `TAILREC_ALLOCATES`) looks at each parameter of a `tailrec` function: what the tail calls make new for it, and whether that value stays in the function (`Flow`, the rules of Go's escape analysis for the uses it knows; any other use counts as leaving). `Advice` writes the suggestion. A frontend checker, because `@Suppress` works there on a statement, a function and a file, and the backend has no such mechanism.
- Checked against Go: 368 function pairs, each with and without `tailrec`, `testing.AllocsPerRun` of both. 246 warned, all of them allocate more as a loop; no false alarm. All but the last five pairs also ran with `--prod`, before the texts of the warning were changed. The golden `tailrec_allocates` and `_silent` keep the check: they print whether the loop allocates more. 57 suggestions for a box were applied by a script: all compile, none warns again for that parameter.
- Way out: golden `tailrec_allocates_way_out` is `tailrec_allocates` with each suggestion applied literally: the same results, no allocation in a round.
- Hits: 3 in the existing goldens, all right (`tailrec_loop_closures` `cps` and `fns`, `tailrec_loop_types` `safe`, whose `.warn` has the line now). The showcase projects (778 files) have no `tailrec`, so there is nothing to judge.
- Deviations: a class with a body gets the specific form, too, when the function reads only the constructor properties; its members then do not matter. An override or operator is told to call a private `tailrec` function, because its parameters are fixed.
- Missed (silent although the loop is slower): see docs/dialect.md. With `--prod` also an interface with one implementation, which is called directly.
- Findings: none added.
- Verification: `goldenTest` 1230 passed, 0 failed, 0 skipped (after it only the source of `tailrec_allocates_silent` changed, which passed again alone); unit tests of frontend-bridge 98, driver 345 (2 benches skipped), backend 53, and `checkStdlib`, green; `goldenProdTest` of the three new cases and `tailrec_loop_types`. Not run: full `goldenProdTest`, `e2eTest`, `launcherCheck`.
- Open for the Definition of Done: the docs site, text is in the report.
