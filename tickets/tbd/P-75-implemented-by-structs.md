# P-75 · Interfaces that a struct or pointer-receiver type of another package satisfies

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling; follow-up of P-60, P-64, P-65, P-66, P-68) |
| Depends on | P-66 |
| Route | scout |
| Spec | docs/dialect.md (Calling Go); docs/adr/0009-go-binding-stubs.md (amendment of 2026-12-04) |

## Goal
A type of a package that the interface's package imports is a subtype of the interface also when it is a struct or satisfies it by pointer (Q381).

## Scope
- in: `bind/internal/walk/implements.go` (`implementedBy` for structs and `viaPointer`), the stub generator
- out: interfaces that Kotlin classes implement (P-46)

## Acceptance criteria
- [ ] a golden case where a struct of an imported package is passed as the interface of the importing package
- [ ] `bind` unit test
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found by P-66 (Q381).
