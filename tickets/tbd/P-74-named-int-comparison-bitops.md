# P-74 · Comparison and bit operations on named Go integer types

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling; follow-up of P-60, P-64, P-65, P-66, P-68) |
| Depends on | P-64 |
| Route | scout |
| Spec | docs/dialect.md (Calling Go); docs/adr/0009-go-binding-stubs.md (amendment of 2026-12-04) |

## Goal
`d > time.Second`, `mode or ModeDir`, `mode and ModePerm` work on values of `Duration` / `FileMode` (Q380).

## Scope
- in: the stub of named integer types (`compareTo`, `or`, `and`, `xor`, `inv`, `shl`, `shr`) and the codegen as the Go operators
- out: conversions between two named types

## Acceptance criteria
- [ ] golden `go_named_int_ops` compiles and runs; the Go is the plain operator
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found by P-64 (Q380).
