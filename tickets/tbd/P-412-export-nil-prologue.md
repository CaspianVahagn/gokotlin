# P-412 · Nil prologue for exported functions that Go calls (Q903)

| Field | Value |
|---|---|
| Stage / WP | pre-beta (open-questions decisions, owner 2026-12-19) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (Nullability, Export to Go); P-346 (nil prologue) |

## Goal
A non-null collection / array parameter of a function Go can call directly is non-nil on entry, as P-346 does for lambdas and Go interface implementations (possibly silently wrong for Go callers today).

## Scope
- in: first check what the `gokt export` wrappers already normalise and record it; then the P-346 prologue (`if p == nil { p = ... }`, only where the body lets the value reach a nullable place) for exported top-level functions and members of exported classes that Go code can call.
- out: internal / private functions (Kotlin callers never pass nil).

## Solution (decided with the owner 2026-12-19)
Reuse the P-346 analysis that decides whether a prologue is needed; extend its set of Go entry points by the exported declarations.

## Acceptance criteria
- [ ] golden `export_nil_prologue` with a Go caller (test fixture) passing nil to `fun f(b: ByteArray)` / `fun g(xs: List<Int>)` that stores into a nullable and tests it: Kotlin sees empty, not null
- [ ] no prologue where the body never reaches a nullable place (golden diff shows none added elsewhere)
- [ ] Q903 closed
- [ ] Definition of Done (CLAUDE.md) satisfied
