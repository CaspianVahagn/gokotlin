# P-231 · Stdlib gaps: `String.toLongOrNull()`, `List.subList` / `takeLast` / `dropLast`, `ByteArray + ByteArray` (GK-056, GK-057, GK-076, GK-086)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave 2 (genki `docs/gokotlin-findings.md`, verified on master after 0.6.1-alpha, 2026-12-11) |
| Depends on | — |
| Route | major |
| Spec | `docs/dialect.md` (stdlib lists, arrays paragraph), `stdlib/src/kotlin/text/Strings.kt`, `stdlib/src/kotlin/Array.kt`, the `List` extensions in `stdlib/src/kotlin/collections/` |

## Goal
JVM Kotlin that uses these everyday functions compiles unchanged. Each one is reproduced on master as `Unresolved reference`.

## Scope
- in: `String.toLongOrNull()` (+ `radix` overload, like `toIntOrNull`); `List<T>.subList(from, to)`, `List<T>.takeLast(n)`, `List<T>.dropLast(n)`; `operator fun ByteArray.plus(ByteArray)` (and `plus(Byte)` if cheap). `ByteArray.copyOfRange` already exists.
- out: other missing stdlib functions (file a Q row per gap found on the way).

## Acceptance criteria
- [ ] `"12".toLongOrNull()` is `12L`, `"x".toLongOrNull()` is null, overflow beyond Int range works (`"9999999999"`)
- [ ] `subList(1, 3)` re-slices with a full slice expression `xs[1:3:3]`, so an `add` to a `MutableList` built from it cannot write into the source (the view shares memory, as on the JVM, for reads); documented in `docs/dialect.md`
- [ ] `takeLast(n)` / `dropLast(n)` clamp like `take` / `drop` (negative count: same rule as the existing `drop`/`take`, documented); the result is a new list (a copy)
- [ ] `a + b` of two `ByteArray` is one `append` into a new slice; golden covers all five functions
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in genki P3/P4/P5; workarounds tagged GK-056/057/076/086 in genki. `List.dropLast` absent while `Array.dropLast` exists (GK-086).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
