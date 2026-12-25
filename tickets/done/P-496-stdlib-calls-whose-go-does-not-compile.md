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
- [x] The probes below give the result of JVM Kotlin (`docs/research/2026-12-stdlib-audit/audit.py`), except where the ticket names a documented difference; a golden holds them, with empty input, the failing case and its exception
- [x] The rejected constructs of the scope compile and match JVM Kotlin
- [x] Generated Go is readable: inline loops or a `slices` / `maps` / `strings` call, no leftover calls of inlined functions, no reflection
- [x] `docs/dialect.md` tables, `not-supported.md` and the guide pages of the docs site list what exists now
- [x] Definition of Done (CLAUDE.md) satisfied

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
- Date: 2026-12-25
- Summary:
  - `Boolean` order: `rt.CompareBools`; `TypeMapper.hasNoGoOrder` includes `Boolean`, so sorts take the `rt.Compare` form (a typed `bool` case, no reflection).
  - `Nothing` as an operand: `divergingOperand` / `orderedOperands` (`LowerUtil`): what Kotlin evaluates before the operand runs, then the operand; the expression around it is not generated. Conditions, templates, casts,
    collection literals, assignments, loops, `throw` too. `cannotComplete` also knows an `if` / `when` whose branches all end, and a block that ends in the middle.
  - `withIndex()` of a sequence: `rt.SeqWithIndex` (`iter.Seq[rt.IndexedValue[T]]`); only a destructuring `for` over the call itself is `rt.SeqIndexed` (stdlib `indexedPairs`, ADR-0023). `println(v)` and `"$v"` of an `IndexedValue` work.
  - `<destruct>`: the parameter of a destructuring lambda that is not inlined is `_t<n>`; also for a `Pair` or data class.
  - `Nothing?` is Go's `any`; `x ?: y` and `x == null` of such a value are decided, a smart cast to it is `null`.
  - `MutableSet.addAll` / `removeAll` / `retainAll` (collection and array) return the changed `Boolean`; unused, nothing of it is generated (Q780 closed).
- Goldens: `boolean_order`, `nothing_operand`, `nothing_operand_branches`, `nothing_operand_sites`, `nothing_operand_enum_error`, `stdlib_probes_top_level`, `run_catching_nothing`, `sequence_with_index`, `null_type_argument`, `null_smart_cast`, `mutable_set_changed`
- Deviations from ticket/spec: none. Still reported, not in the scope: an enum entry with an argument of type `Nothing` (new diagnostic, was Go that does not compile), `Set<Nothing?>`, `Map<String, Nothing?>` given as `Map<String, Int?>` (maps of other Go types), `null as List<Int>?`, `for (p in list.withIndex())` without destructuring
- Changed golden: `list_clear_gc` lost `_ = len(*xs)` where the result of `removeAll` / `retainAll` is not used
- Findings: none
- Verification: `./gradlew goldenTest` 849 passed, 0 failed; `:compiler:backend:test :compiler:driver:test :compiler:goast:test :compiler:frontend-bridge:test` and `launcherCheck` successful (launcher Go unchanged); `rt`: `go vet`, `go test` ok; the probes also with `--prod`. The new goldens fail with the compiler of HEAD (eca996a2). Docs site sources edited, not published
