# P-427 · `for (x in floatArray)` / `DoubleArray` / `BooleanArray` (and the other primitive arrays) iterate as documented (EV-010)

| Field | Value |
|---|---|
| Stage / WP | post-0.15, findings of the eva-ui-task-manager demo (gogpu/ui) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; eva-ui-task-manager `docs/gokotlin-findings.md` |

## Goal
`for (v in a)` compiles to `for _, v := range a` for every primitive array, as dialect.md states.

## Scope
- in: the construct below, its neighbours named in the acceptance criteria
- out: other findings of the same app (their own tickets P-425..P-434)

## Repro / context
```kotlin
fun main() { val a = FloatArray(3); var s = 0f; for (v in a) s += v; println(s) }
```
Today: `'hasNext()' cannot be called on 'iterator()'` and `Method 'next()' cannot be called on 'iterator()'` (also `DoubleArray`, `BooleanArray`; `IntArray` works). Likely missing `operator` modifiers on the stdlib's `FloatIterator` / `DoubleIterator` / `BooleanIterator` or on the arrays' `iterator()`.

Source: eva-ui-task-manager `docs/gokotlin-findings.md` (full text, diagnostic, workaround site `// EV-NNN`). Q rows: Q1081.

## Acceptance criteria
- [ ] golden `primitive_array_for_all` covers `Byte/Short/Int/Long/Float/Double/Char/Boolean/UByte...` arrays (whichever the stdlib has) with `for`, `withIndex`, `indices`
- [ ] a stdlib audit lists any other array type without iteration; dialect.md matches the result
- [ ] the eva workaround can be removed (say which `// EV-NNN` site; the sentinel updates the app)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-21
- Summary: the four stdlib iterator classes `BooleanIterator`, `ShortIterator`, `FloatIterator`, `DoubleIterator` (`stdlib/src/kotlin/collections/Collections.kt`) now declare `public abstract operator fun hasNext(): Boolean` and `next(): <T>`, copied from `IntIterator`. `for (v in a)` over every primitive array then lowers to `for _, v := range a`.
- Audit: the stdlib (`stdlib/src/kotlin/Array.kt`) has `Array<T>`, `BooleanArray`, `CharArray`, `ByteArray`, `ShortArray`, `IntArray`, `LongArray`, `FloatArray`, `DoubleArray`. All have `iterator()`, and every iterator class now has its members. There is no `UByteArray` or other unsigned array in the stdlib, so nothing else is missing. `withIndex()` and `indices` already worked over them. dialect.md already states this, so it is unchanged.
- Deviations from ticket/spec (+ ADR link): none.
- Findings / open questions added to docs/open-questions.md: none. Q1081 moved to docs/close_questions.md (resolved).
- EV workaround: `/home/caspian/development/gokotlin/eva-ui-task-manager/src/main/kotlin/eva/hud/Layout.kt:128` (`// EV-010`, `for (k in rowH.indices) sum += rowH[k]`) can be turned back into `for (h in rowH)`. The app is not touched here.
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=primitive_array_for_all` -> PASS (golden `tests/golden/primitive_array_for_all/`, generated `.go` read: `for _, v := range` for all primitive arrays, `for i, v := range` for `withIndex()`, `for i := 0; i < _t1; i++` for `indices`).
