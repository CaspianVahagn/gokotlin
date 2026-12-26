# P-503 · Numbers, `kotlin.random` and arrays: `roundToInt`, `mod`, `absoluteValue`, `Random`, `intArrayOf().map`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | P-497 |
| Route | scout |
| Spec | docs/dialect.md; `docs/research/2026-12-stdlib-audit/README.md` |

Decided by the owner on 2026-12-25: ADR-0021, amendments.

## Goal
The usual functions of numbers and arrays exist (closes Q664, Q592).

## Scope
- in: ranges of `Double` and `Float` (PH-001 of gokt-physics): `1.5 in 1.0..2.0`, `ClosedFloatingPointRange`, `coerceIn(range)`; `roundToInt`, `kotlin.random.Random(seed)` (PH-007)
- in: the probes; rounding as Kotlin (`2.5.roundToInt()` is 3, `(-2.5).roundToInt()` is -2, NaN throws); `coerceIn(range)`; ranges of `Double` and `String` in `in`
- in: `kotlin.random.Random` on `math/rand/v2`: `Random.nextInt()` etc. A seeded `Random(1)` gives other numbers than Kotlin's `XorWowRandom` (Kotlin does not promise the algorithm): documented difference
- in: `IntArray`, `DoubleArray`, ... with the functions of P-497 / P-498; `+` of arrays; `sortedArray`, `sliceArray`, `flatten`

## Acceptance criteria
- [ ] The probes below give the result of JVM Kotlin (`docs/research/2026-12-stdlib-audit/audit.py`), except where the ticket names a documented difference; a golden holds them, with empty input, the failing case and its exception
- [ ] Generated Go is readable: inline loops or a `slices` / `maps` / `strings` call, no leftover calls of inlined functions, no reflection
- [ ] `docs/dialect.md` tables, `not-supported.md` and the guide pages of the docs site list what exists now
- [ ] Docs site pages brought up to date, limits that no longer hold removed, examples run (owner request 2026-12-25): `../gokotlinDocs/src/content/docs/guide/collections.mdx`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Probes that fail with 0.19.0-alpha (69)
```kotlin
"(hello)".removeSurrounding("(", ")")
"'hello'".removeSurrounding("'")
"abc".random() in "abc"
listOf(1, 2, 3).shuffled().size
listOf(1, 2, 3).random() > 0
emptyList<Int>().randomOrNull()
mutableListOf(3, 1, 2).apply { shuffle() }.size
(1..5).random() in 1..5
(1.0..2.0).contains(1.5)
1.5 in 1.0..2.0
"b" in "a".."c"
3.coerceIn(1..2)
(1..5).shuffled().size
(-7).mod(3)
(-7).floorDiv(2)
5.5.roundToInt()
(-5.5).roundToInt()
2.5.roundToLong()
kotlin.math.truncate(-2.5)
(-5).absoluteValue
(-5).sign
kotlin.math.log2(8.0)
kotlin.math.log(8.0, 2.0)
kotlin.math.cbrt(27.0)
5.countOneBits()
8.countTrailingZeroBits()
8L.countLeadingZeroBits()
5.takeHighestOneBit()
5.equals(5)
kotlin.random.Random.nextInt(5) < 5
kotlin.random.Random(1).nextInt(1, 2)
2.5.roundToInt()
(-2.5).roundToInt()
0.5.roundToInt()
Double.NaN.roundToInt()
0.0.equals(-0.0)
arrayOf(3, 1, 2).sortedArray().toList()
arrayOf(1, 2, 3).withIndex().count()
arrayOf(1, 2) + 3
arrayOf(1, 2, 3).sliceArray(0..1).toList()
arrayOf(1, 2, 3).first { it > 1 }
arrayOf(1, 2, 3).fold(0) { a, x -> a + x }
intArrayOf(3, 1, 2).sortedArray().toList()
intArrayOf(3, 1, 2).sortedDescending()
intArrayOf(3, 1, 2).map { it + 1 }
intArrayOf(3, 1, 2).filter { it > 1 }
intArrayOf(3, 1, 2).maxOrNull()
intArrayOf(3, 1, 2).average()
intArrayOf(3, 1, 2).indexOf(1)
intArrayOf(3, 1, 2).sumOf { it * 2 }
intArrayOf(3, 1, 2).reversed()
intArrayOf(3, 1, 2).reversedArray().toList()
intArrayOf(3, 1, 2).fold(0) { a, x -> a + x }
intArrayOf(3, 1, 2).reduce { a, x -> a + x }
intArrayOf(3, 1, 2).toSet().size
intArrayOf(3, 1, 2).withIndex().count()
intArrayOf(3, 1, 2).zip(intArrayOf(1, 2, 3))
intArrayOf(3, 1, 2).binarySearch(1) >= 0
intArrayOf(1) + 2
intArrayOf(3, 1, 2).getOrNull(9)
intArrayOf(3, 1, 2).firstOrNull { it > 5 }
intArrayOf(3, 1, 2).minOrNull()
intArrayOf(3, 1, 2).mapIndexed { i, x -> i * x }
intArrayOf(3, 1, 2).groupBy { it % 2 }.size
intArrayOf(3, 1, 2).toTypedArray().size
doubleArrayOf(1.5, 2.5).average()
arrayOf(1, 2).toString().length > 3
arrayOf("b", "a").sortedArray().toList()
arrayOf(arrayOf(1), arrayOf(2)).flatten()
```

## Completion note
- Date: 2026-12-26
- Summary: `ArraySource<out E>` is the common supertype of the array classes and each reading function of a list is declared once on it (`collections/ArrayFunctions.kt`, `asList()` is the same memory), so ADR-0064's one body per function holds; functions that give an array are in `Array.kt`. `Numbers.kt`, `math/Math.kt` (rounding, `absoluteValue`, `sign`, logarithms), `rt/bits.go`; `kotlin.random.Random` is `*rt.Random` (`rt/random.go`, `math/rand/v2`; `RandomDefaultLowering` for the object). Closed ranges of `Double`, `Float`, `String` and any `Comparable` (also `x in a..b` of a `T : Comparable<T>`) are comparisons (`ClosedRangeLowering`). Goldens `array_functions`, `numbers_random_ranges`. Closes Q664, Q592.
- Probes: 67 of 69 give the JVM result; the other 2 print an array (`arr + x`), where gokotlin prints the elements and the JVM an identity.
- Deviations: seeded `Random` gives other numbers than Kotlin/JVM (named in the ticket); `ArraySource` is visible to user code (documented as no type to use); `sortedArrayWith`, `sortBy`, `isSorted*`, `allEqual*` of arrays are left (P-610); no `not-supported.md` exists in the repo (the docs site text is in the hand-over).
- Verification: JVM Kotlin comparison of the golden programs, normal and `--prod`; `:compiler:backend:test`, `:compiler:driver:test`, `:compiler:frontend-bridge:test`, `:stdlib:checkStdlib`, 324 related golden cases (the changed ones rewritten: array and vararg loops are `range` loops and `slices` / `strings` calls now), `go vet` / `go test` of `rt`: pass. `collection_changing` differs on this branch before the change as well (fixed on master by ccdba589). Full gate: not run here.
