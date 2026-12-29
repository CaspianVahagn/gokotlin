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
- [ ] The Go of the example `guide/functions-and-lambdas/tailrecFast` of the docs site has the check once, before the loop
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Seen in the docs examples (2026-12-29). No wrong result, a comparison in each round.

## Completion note
