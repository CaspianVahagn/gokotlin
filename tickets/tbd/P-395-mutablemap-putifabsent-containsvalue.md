# P-395 · stdlib: `MutableMap.putIfAbsent`, `Map.containsValue`, `MutableSet` `+=`

| Field | Value |
|---|---|
| Stage / WP | S9 hardening |
| Depends on | — |
| Route | drone |
| Spec | docs/spec/ (stdlib), stdlib/src |

## Goal
Add the missing stdlib members found while writing the P-393 golden.

## Scope
- in: `MutableMap.putIfAbsent(k, v): V?`, `Map.containsValue(v): Boolean` (Kotlin semantics, `==` equality), check whether `MutableSet` / `MutableCollection` `plusAssign` (`s += x` on a `val`) resolves and add it if missing.
- out: `Set<Any>` / `Map<Any, V>` keys (refused by the P-18 key rule).

## Deliverables
- `stdlib/src/...` (inline Kotlin first, per CLAUDE.md conventions)
- `tests/golden/map_put_if_absent_contains_value/` (new)

## Acceptance criteria
- [ ] golden covers `putIfAbsent` (absent, present, present with null value for `V?`), `containsValue` (present, absent, a data class value), `s += x` on a `val` `MutableSet<String>`
- [ ] Definition of Done (CLAUDE.md) satisfied, docs site stdlib/collections page if it lists map members
