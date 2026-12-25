# P-496 · Stdlib calls whose Go does not compile: `Boolean` order, `Nothing` in `runCatching`, `withIndex()` of a sequence

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; `docs/research/2026-12-stdlib-audit/README.md` |

## Goal
The probes compile, or are a diagnostic where the construct is unsupported.

## Evidence (0.19.0-alpha)
- `Boolean` is `Comparable`: `sorted`, `sortedDescending`, `max`, `sortedBy { it.flag }` generate `<` on `bool`
- `runCatching { error("x") }.recover { 7 }`, `runCatching { requireNotNull(null as Int?) }`: the success branch stores a `struct{}` in a `Result[int]`
- `sequence.withIndex()` followed by any operator other than a destructuring `for`: a `Seq2` is passed as a `Seq`

## Scope
- in: also valid Kotlin that is rejected with a message of the compiler's inside: `mutableSet.addAll(list)` whose result is used or that is the last expression of a lambda (`unsupported: WhileLoop (origin GOKT_RANGE_VALUE)`), `{ (i, x) -> }` over `withIndex()` (`name '<destruct>'`), `listOf(null, null)`, `listOf("a" to null)`, `Pair(1, null)`, `Triple(1, "a", null)`, `mapOf("a" to null)` (no Go type for `Nothing?`)
- in: `MutableSet.addAll` / `removeAll` / `retainAll` return the changed `Boolean` (Q780: `val r = s.addAll(xs)` prints `kotlin.Unit`, silently wrong)
- ADR-0023, amendments: `withIndex()` of a sequence outside a destructuring `for` is an `iter.Seq[rt.IndexedValue[T]]`; also `val s = seq.withIndex(); for ((i, x) in s)`

## Acceptance criteria
- [ ] The probes below give the result of JVM Kotlin (`docs/research/2026-12-stdlib-audit/audit.py`), except where the ticket names a documented difference; a golden holds them, with empty input, the failing case and its exception
- [ ] The rejected constructs of the scope compile and match JVM Kotlin
- [ ] Generated Go is readable: inline loops or a `slices` / `maps` / `strings` call, no leftover calls of inlined functions, no reflection
- [ ] `docs/dialect.md` tables, `not-supported.md` and the guide pages of the docs site list what exists now
- [ ] Definition of Done (CLAUDE.md) satisfied

## Probes that fail with 0.19.0-alpha (11)
```kotlin
sequenceOf(1, 2).withIndex().map { it.index }.toList()
runCatching { error("x") }.recover { 7 }.getOrNull()
listOf(true, false).sorted()
runCatching { requireNotNull(null as String?) }.exceptionOrNull()?.message
listOf(true, false).sortedDescending()
listOf(true, false).max()
listOf(true to 1, false to 2).sortedBy { it.first }
runCatching { requireNotNull(null as Int?) }.isFailure
runCatching { checkNotNull(null as Int?) }.isFailure
sequenceOf(5, 6).withIndex().toList().size
sequenceOf(5, 6).withIndex().filter { it.index > 0 }.count()
```

## Completion note
