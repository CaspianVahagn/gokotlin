# P-25 · Hash-bucket map for keys by `equals`/`hashCode` (lists, custom `equals`)

| Field | Value |
|---|---|
| Stage / WP | S2 (plan), post-POC; split from P-18 by the owner decision of 2026-12-03 |
| Depends on | P-18 |
| Route | research → scout |
| Spec | docs/open-questions.md Q11; P-18 ADR; docs/adr/0004 (collections) |

## Goal
Keys that a Go map cannot compare (lists, data classes with non-comparable fields, classes with their own `equals`) work through `rt.HashMap` / `rt.HashSet` (buckets by `hashCode`, `equals` inside), **in concrete code only**.

## Scope
- in: `Set<List<Int>>`, `Map<List<Int>, V>`, data-class keys with a `List` field, custom-`equals` keys; printing, equality, `keys`/`values`/`entries`, the common transforms
- in: a diagnostic when such a map reaches generic code (`fun <K, V> f(m: Map<K, V>)`) or a Go function, instead of a second representation in generic code
- out: insertion order (Q197: Go map order stays), ordered maps

## Acceptance criteria
- [ ] ADR (representation, the generic-code limit, cost); golden cases `set_of_lists`, `map_custom_equals`, a diagnostic case for generic code
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Only start when a program needs it (owner decision 2026-12-03: option (a) of P-18 first).

**Deferred (owner decision 2026-12-03): after the alpha phase, or with alpha.2 at the earliest.** Until then a non-comparable key (a `List`, a data class with a `List` / `Double` / nullable field, a class with its own `equals`) is a compile-time diagnostic (ADR-0024); workarounds: a data class of comparable fields, a `joinToString` string key, a value class.
