# P-18 · Map/set keys by `equals`/`hashCode`, `rt`-free lookups (from P-10)

| Field | Value |
|---|---|
| Stage / WP | S2 (plan), post-POC; split from P-10 on 2026-12-02 |
| Depends on | R-01, P-10 |
| Route | research → scout |
| Spec | docs/open-questions.md Q11 Q67 Q73; docs/adr/0004 (collections) |

## Goal
`Map` / `Set` keyed by a data class or a class with `equals`/`hashCode` behaves as in Kotlin; common map lookups need no `rt`.

## Scope
- in: Q11 class-typed keys (a representation decided in an ADR: comparable value keys for data classes of comparable fields, a hash-bucket map otherwise); Q67 statement-level `_, ok := m[k]`; Q73 `make`-based preallocation
- out: everything else of P-10

## Acceptance criteria
- [ ] ADR; golden cases `map_data_class_keys`, `set_custom_equals`, `map_lookup_no_rt`
- [ ] Q11 Q67 Q73 dispositioned; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
