# P-796 · `ByteArray` in the public API of an exported library: `[]int8` or `[]byte`

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-514 |
| Route | research |
| Spec | D2, ADR-0053, P-419, P-235 |

## Goal
The owner can decide which Go type a `ByteArray` has in the API of a library that Go programs import.

## Scope
- in: today every `ByteArray` of such an API is `[]int8` (only a property of a class with struct tags is `[]byte`, P-419), so a Go caller of goktmark has to write `rt.Int8s(src)`
- in: compare at least: `[]byte` twins or wrappers only at the exported boundary; `ByteArray` as `[]byte` everywhere with a signed read; the present state with better documentation
- in: for each: what it breaks, copies or not, speed in goktmark and gokt-1brc, readability of the generated Go, `List<ByteArray>`, function types, interfaces
- out: the implementation (a ticket after the decision)

## Decision (owner, 2026-12-29)
`[]byte` in the signatures that Go callers see, `[]int8` stays inside; both are views of the same memory, nothing is copied. This breaks Go callers of exported functions, which is fine in alpha: on 2026-12-29 the only hand-written Go that depends on it is `tests/e2e/gin_sqlite/app_test.go` and `tests/interop/export_nil_prologue/nil_test.go`; the showcase has none.
- The comparison is short: this variant against `[]byte` everywhere, with the rules for interfaces, function types, `List<ByteArray>` and nullable arrays. If it finds a reason against the decision, it goes back to the owner.
- An ADR and an implementation ticket follow.

## Deliverables
- `docs/research/` – the comparison with a recommendation; an ADR after the decision

## Acceptance criteria
- [ ] A small Go program that calls goktmark in each variant is in the report
- [ ] Decision of the owner recorded
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Source: the viability review of 0.21.0-alpha (owner, 2026-12-28).
- Breaking changes are cheap in alpha and expensive later, so decide before a beta.

## Completion note
