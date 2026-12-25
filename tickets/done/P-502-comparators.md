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
- [x] The probes below give the result of JVM Kotlin (`docs/research/2026-12-stdlib-audit/audit.py`), except where the ticket names a documented difference; a golden holds them, with empty input, the failing case and its exception
- [x] Generated Go is readable: inline loops or a `slices` / `maps` / `strings` call, no leftover calls of inlined functions, no reflection
- [x] `docs/dialect.md` tables, `not-supported.md` and the guide pages of the docs site list what exists now
- [x] Docs site pages brought up to date, limits that no longer hold removed, examples run (owner request 2026-12-25): `../gokotlinDocs/src/content/docs/guide/collections.mdx`
- [x] Definition of Done (CLAUDE.md) satisfied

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

- Date: 2026-12-25
- Summary: `naturalOrder`, `reverseOrder`, `nullsFirst`, `nullsLast`, `compareBy` of 2, 3 and `vararg` selectors, `thenDescending` (`Comparator.kt`); `String.CASE_INSENSITIVE_ORDER` (`String` has a companion, `rt.CaseInsensitiveOrder`); `minWith` / `maxWith` / `minOfWith` / `maxOfWith` with their `OrNull` forms (`collections/Comparing.kt`); `Sequence.sortedWith`; `sortedBy` / `sortedByDescending` / `sortBy` with a nullable key; enum keys are `cmp.Compare`, two nullable ordered keys `rt.ComparePtrs` / `rt.CompareFloatPtrs`. `Set` / `Iterable` / `Array` / `Sequence` `sortedBy` have `Double` / `Float` forms (needed for overload resolution; the first three now order NaN as `List` does). All 10 probes equal JVM Kotlin. Goldens `comparator_probes`, `comparator_orders`; rt `TestComparePtrs`, `TestCompareIgnoreCase`.
- Deviations from ticket/spec (+ ADR link): `maxOfWith` / `minOfWith` are on lists and sets only; no `Map` forms of `maxWith`. Keys of `compareBy` with four or more selectors are boxed (`rt.CompareValues`). `CASE_INSENSITIVE_ORDER` works by code point, not UTF-16 `Char`. The empty-collection exception says "Collection is empty." as `minBy` does here (JVM: no message). Docs site pages: text in the hand-off report.
- Findings / open questions added to docs/open-questions.md: none (noticed bugs are in the hand-off report)
- Verification: full `goldenTest` 802 passed, 4 golden diffs that are the intended new Go (`comparator_typed_keys`, `stdlib_followups_q1047`, `stdlib_gaps_q610`, `string_indices_trim_predicate`), updated and passing; `:compiler:backend:test`, `:stdlib:checkStdlib`, `launcherCheck` pass; `rt` gofmt, `go vet`, `go test ./...` pass.
