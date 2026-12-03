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

## Owner decisions (2026-12-03)
- Q11: **option (a) only.** A data class whose fields are all comparable (recursively: nested data classes through generated key structs) is a Go value key (`map[PointKey]V`); every other class-typed key (custom `equals`, non-comparable fields such as a `List`, lists as keys) keeps a clear diagnostic that names the alternatives (an `Int`/`String`/data-class key).
- The hash-bucket map (`rt.HashMap`, keys by `hashCode`/`equals`) is **not** part of P-18; it is ticket P-25, for concrete code only, if a program needs `Set<List<Int>>` or custom-equals keys.
- Q67 (`v, ok := m[k]` without `rt`) and Q73 (`make` preallocation) as in the scope.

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
