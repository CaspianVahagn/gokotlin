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
