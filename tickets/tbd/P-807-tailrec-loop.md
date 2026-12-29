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
- [ ] A depth of 50 million gives the result of the JVM, normal and `--prod`
- [ ] A lambda that captures a parameter sees the value of its own round
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by the compiler part of P-514 (2026-12-29); the same with 0.21.0-alpha.

## Completion note
