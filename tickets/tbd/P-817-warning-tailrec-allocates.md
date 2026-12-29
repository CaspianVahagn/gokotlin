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
- in: hits on the goldens and the showcase projects, each judged

## Measured (2026-12-29, the merged compiler of P-807, loaded machine)

| Example | loop | plain recursion | way out |
|---|---|---|---|
| binary search with `r: Range` (2 rounds with a new one) | 40 ns, 2 allocations | 12 ns, 0 | `low`, `high`: 7 ns |
| sum with a lambda that grows, 50 rounds | 1390 ns, 50 allocations | 570 ns, 0 | `total: Int`: 21 ns |
| largest element, `best: Int?` is the result, 100 rounds | 1570 ns, 100 allocations | 1770 ns, 100 (no warning) | `best: Int` from the first element: 84 ns |

The sources of the first are in `docs/dialect.md`.

## Acceptance criteria
- [ ] The first two are reported at the argument; the third, an accumulator list and plain numbers and strings are silent
- [ ] The way out in each message compiles and does not allocate
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
