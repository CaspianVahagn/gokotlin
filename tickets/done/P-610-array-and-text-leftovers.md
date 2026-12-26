# P-610 · Leftovers of P-503 / P-500 / P-531: in-place sorting of arrays, three readability points

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib), 0.20.0-alpha |
| Depends on | P-503, P-500, P-531 |
| Route | scout |
| Spec | docs/dialect.md; ADR-0064 |

## Goal
The functions of arrays that are still missing exist, and three places of readable Go are tidied.

## Scope
- in: `sortedArrayWith`, `sortBy`, `sortByDescending`, `sortWith` of arrays where they are missing, `isSorted*`, `allEqual*` of arrays (each is `Unresolved reference` today)
- in: `contentHashCode()` of arrays (`Unresolved reference`, found in the review)
- in: `a.last().code - b.last().code` makes `_t1 := strutil.LastChar(a)` although nothing between has an effect (golden `stdlib_collection_gaps`)
- in: `xs.shuffled()` / `random()` copy `rt.DefaultRandom` to a local `random` (golden `numbers_random_ranges`)
- in: `"abcd".chunked(2) { it.toString() }` warns "Redundant call of conversion method", which is right here (the transform gets a `String`) and wrong on the JVM
- out: `toByteArray(Charsets.UTF_8)` (Q496); `CharSequence` as a type of user code (Q1051)

## Acceptance criteria
- [x] Goldens with the output of JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Nothing here is silently wrong.

## Completion note
- Date: 2026-12-26
- Summary: `stdlib/src/kotlin/collections/ArraySorting.kt` (golden `array_sorting`); `ExperimentalStdlibApi` declared so that `@OptIn` of `allEqual` compiles; `rt.DefaultRandom` is passed to an inlined function without a local (`ReturnableBlocks`); the redundant conversion warning of `chunked` / `windowed` transforms is dropped (`ConversionNoise`, FIR, before fir2ir).
- Deviations from ticket/spec: the `_t1` of `a.last().code - b.last().code` was already gone at the start of the ticket. `sortWith(comparator, fromIndex, toIndex)` is not provided. The sorts take `Array<T>`, not `Array<out T>`.
- Findings / open questions added: P-650, P-652
- Verification: golden `array_sorting` (output of JVM Kotlin), `numbers_random_ranges` updated.
