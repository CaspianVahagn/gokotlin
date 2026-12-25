# P-506 · Maps and sets in insertion order and sorted maps

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | P-497 |
| Route | major |
| Spec | docs/dialect.md; `docs/research/2026-12-stdlib-audit/README.md` |

Decided by the owner on 2026-12-25: ADR-0060.

## Goal
`LinkedHashMap` / `linkedMapOf` and `LinkedHashSet` / `linkedSetOf` keep insertion order, as types of their own.

## Scope
- in: ADR-0060, points 1, 2, 4 and 5: `rt` types with Go tests, the functions of P-497 on them, `toMap()` / `toMutableMap()` / `toSet()`, the diagnostic for every implicit conversion; the launcher and the golden `collection_aliases`
- in: speed and memory against `map[K]V` and `rt.HashMap` (experiment E5 of the research)
- out: sorted maps and sets, `withDefault`

## Acceptance criteria
- [x] The probes below, without the sorted collections and `withDefault`, give the result of JVM Kotlin (`docs/research/2026-12-stdlib-audit/audit.py`), except where the ticket names a documented difference; a golden holds them, with empty input, the failing case and its exception
- [x] Generated Go is readable: inline loops or a `slices` / `maps` / `strings` call, no leftover calls of inlined functions, no reflection
- [ ] `docs/dialect.md` tables (done), `not-supported.md` and the guide pages of the docs site list what exists now (with the sentinel, see the note)
- [ ] Docs site pages brought up to date, limits that no longer hold removed, examples run (owner request 2026-12-25): `../gokotlinDocs/src/content/docs/guide/collections.mdx`
- [x] Definition of Done (CLAUDE.md) satisfied

## Probes that fail with 0.19.0-alpha (8)
```kotlin
linkedMapOf("z" to 1, "a" to 2).keys.first()
mapOf(2 to 5, 1 to 9).toSortedMap().keys.first()
sortedMapOf(2 to 5, 1 to 9).firstKey()
mutableMapOf(1 to 1).withDefault { 0 }.getValue(5)
linkedSetOf(3, 1).first()
sortedSetOf(3, 1).first()
setOf(3, 1).toSortedSet().first()
LinkedHashSet<Int>().size
```

## Completion note
- Date: 2026-12-25
- Summary: `LinkedHashMap` / `LinkedHashSet` are `*rt.LinkedMap` / `*rt.LinkedSet`, or `*rt.HashMap` / `*rt.HashSet` for a key that Go's `==` does not compare as Kotlin does; `keys` / `values` / `entries` are live views. The functions of a map and a set keep one body: their receiver is `MapLike` / `SetLike`, which the lowering `LikeReceivers` replaces by the class of the argument before inlining. Every implicit conversion is an error of the frontend, `LinkedMismatch` adds the copy to its text. `rt/linkedjson` gives JSON in insertion order. The launcher and the golden `collection_aliases` use `mutableMapOf()`.
- Deviations from ticket/spec: none from ADR-0060; the design, the experiment E5 and the JSON package are in its new section "Implementation". `filter`, `+`, `-`, `mapValues` and `mapKeys` of a linked map give a `Map` without order (Kotlin: a `LinkedHashMap`); the forms with a destination keep it.
- Findings: ticket P-621 (`count()` / `any()` / `none()` of a map, `for (e in map)`; also for a plain `Map`). Before this ticket `encoding/json` wrote an `rt.HashMap` as `{}` without a message; now it is written, or is an error.
- Goldens: `linked_map_order`, `linked_map_operations`, `linked_map_changed`, `linked_map_json`, `linked_map_library` (with header), `linked_map_mismatch`, `linked_map_unsupported`; changed: `collection_aliases` (source), `stdlib_primitive_array_ops` (`LinkedHashMap(m)`).
- Verification: output equal to JVM Kotlin, normal and `--prod` (probes and goldens); `audit.py` over all 1605 probes: no result worse than with master, the three linked probes now match; 335 related goldens pass except `collection_changing`, whose Go here is the one that master has since ccdba589; `:compiler:backend:test`, `:compiler:driver:test`, `:compiler:frontend-bridge:test`, `:stdlib:checkStdlib`, `launcherSync` (no change of `gokt/`), `go vet` and `go test` in `rt` pass. The full `goldenTest` runs with the sentinel.
- Docs site: not changed in this lane (shared sources in `../gokotlinDocs`); the text for its pages is in the report to the sentinel.
