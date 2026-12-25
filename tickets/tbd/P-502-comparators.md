# P-502 · Comparators: `naturalOrder`, `reverseOrder`, `nullsFirst`, `compareBy(a, b)`, nullable sort keys

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; `docs/research/2026-12-stdlib-audit/README.md` |

No ADR question (research `adr-collections.md`): may start at any time.

## Goal
The usual ways to sort work.

## Scope
- in: the probes; `reversed()` and `then...` of a comparator, `minWith` / `maxWith` and their `OrNull` / `Of` forms, `String.CASE_INSENSITIVE_ORDER`, `sortedBy { nullable }` (null first, as Kotlin)
- in: typed comparisons as in P-468, no boxing per comparison

## Acceptance criteria
- [ ] The probes below give the result of JVM Kotlin (`docs/research/2026-12-stdlib-audit/audit.py`), except where the ticket names a documented difference; a golden holds them, with empty input, the failing case and its exception
- [ ] Generated Go is readable: inline loops or a `slices` / `maps` / `strings` call, no leftover calls of inlined functions, no reflection
- [ ] `docs/dialect.md` tables, `not-supported.md` and the guide pages of the docs site list what exists now
- [ ] Docs site pages brought up to date, limits that no longer hold removed, examples run (owner request 2026-12-25): `../gokotlinDocs/src/content/docs/guide/collections.mdx`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Probes that fail with 0.19.0-alpha (10)
```kotlin
listOf(3, 1, 2).sortedWith(naturalOrder())
listOf(3, 1, 2).sortedWith(reverseOrder())
listOf("b", null, "a").sortedWith(nullsFirst())
listOf("b", null, "a").sortedWith(nullsLast(naturalOrder()))
listOf("b", "A").sortedWith(String.CASE_INSENSITIVE_ORDER)
listOf(1 to "a", 2 to null).sortedBy { it.second }
listOf("a", "bb").maxWith(compareBy { it.length })
listOf("a", "bb").maxWithOrNull(compareBy { it.length })
listOf("a", "bb").maxOfWith(naturalOrder()) { it }
listOf("b1", "a1", "b0").sortedWith(compareBy({ it[0] }, { it[1] }))
```

## Completion note
