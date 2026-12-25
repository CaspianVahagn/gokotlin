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
- [ ] The probes below, without the sorted collections and `withDefault`, give the result of JVM Kotlin (`docs/research/2026-12-stdlib-audit/audit.py`), except where the ticket names a documented difference; a golden holds them, with empty input, the failing case and its exception
- [ ] Generated Go is readable: inline loops or a `slices` / `maps` / `strings` call, no leftover calls of inlined functions, no reflection
- [ ] `docs/dialect.md` tables, `not-supported.md` and the guide pages of the docs site list what exists now
- [ ] Docs site pages brought up to date, limits that no longer hold removed, examples run (owner request 2026-12-25): `../gokotlinDocs/src/content/docs/guide/collections.mdx`
- [ ] Definition of Done (CLAUDE.md) satisfied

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
