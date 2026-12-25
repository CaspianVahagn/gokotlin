# P-497 · One set of collection functions for lists, sets, map views and ranges

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | P-496 |
| Route | major |
| Spec | docs/dialect.md; `docs/research/2026-12-stdlib-audit/README.md` |

Decided by the owner on 2026-12-25: ADR-0021, amendments.

## Goal
`map`, `filter`, `fold`, `max`, `joinToString`, ... work on every `Iterable`: `List`, `Set`, `Map` (entries), `keys`, `values`, `IntRange` / `LongRange` / `CharRange` / progressions.

## Why first
The functions exist per receiver (`List<T>`, some again for `Set`, `Map`, `IntRange`, `Sequence`, arrays), so every new one has to be written up to seven times and most receivers miss most of them. `setOf(1, 2).first()`, `map.keys.joinToString()` and `(1..5).fold(...)` are ordinary Kotlin. The tickets P-498..P-503 get smaller when a function is written once.

## Scope
- research first (half a day, ends in an ADR): how an `Iterable<T>` receiver of an inline function is lowered by the static type of the argument (slice, Go map of a set, map entries, counted loop of a range), without an interface value and without a copy. Alternative: generate the receiver variants from one source at stdlib build time
- in: all functions that `List` has today, for the other receivers; `Set` where an `Iterable` / `Collection` is expected; `(1..5).contains`, `==`, `toString`, `withIndex`
- cost: the stdlib is compiled with every program (docs/research/2026-12-compiler-cost-and-bootstrap.md); measure build time and generated size before and after
- in: `guide/control-flow.mdx:130` of the site says `(1..5).toList()` is not available; it is (line 128)
- note: `first()`, `zip`, `joinToString` of a set follow Go's order; those probes cannot match the JVM
- out: new functions (the tickets below); insertion order (P-506)

## Acceptance criteria
- [ ] The probes below give the result of JVM Kotlin (`docs/research/2026-12-stdlib-audit/audit.py`), except where the ticket names a documented difference; a golden holds them, with empty input, the failing case and its exception
- [ ] ADR; build time of `hello` and `nats-gokt` before and after in the Completion note
- [ ] Generated Go is readable: inline loops or a `slices` / `maps` / `strings` call, no leftover calls of inlined functions, no reflection
- [ ] `docs/dialect.md` tables, `not-supported.md` and the guide pages of the docs site list what exists now
- [ ] Docs site pages brought up to date, limits that no longer hold removed, examples run (owner request 2026-12-25): `../gokotlinDocs/src/content/docs/guide/collections.mdx`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Probes that fail with 0.19.0-alpha (76)
```kotlin
mapOf(1 to "a").getOrElse(2) { "z" }
listOf("z", "a", "m").associateWith { it.length }.keys.joinToString()
listOf("z", "a", "m").groupBy { it }.keys.joinToString()
mapOf(1 to "a", 2 to "b") - listOf(1)
mapOf(1 to 5, 2 to 9).maxByOrNull { it.value }?.key
mapOf(1 to 5, 2 to 9).maxBy { it.value }.key
mapOf(1 to 5, 2 to 9).minOf { it.value }
(null as Map<Int, Int>?).orEmpty()
emptyMap<Int, Int>().ifEmpty { mapOf(1 to 1) }
mapOf(1 to 5).onEach { print(it.key) }.size
mapOf(1 to 5).firstNotNullOfOrNull { it.value }
mapOf("b" to 1).entries.joinToString()
setOf("z", "a").first()
setOf(1, 2) union setOf(3)
setOf(1, 2) intersect setOf(2)
setOf(1, 2) subtract setOf(2)
setOf(1, 2).containsAll(setOf(1))
setOf(1, 2).sortedDescending()
setOf(2, 1).joinToString()
setOf(1, 2).max()
setOfNotNull(1, null)
setOf(1, 2).groupBy { it % 2 }.size
setOf(1, 2).partition { it > 1 }
setOf(1, 2).associateWith { it }.size
setOf(1).single()
setOf(1, 2).elementAt(1)
setOf(1, 2).indexOf(2)
setOf(1, 2).fold(0) { a, x -> a + x }
setOf(1, 2).find { it > 1 }
setOf(1, 2).flatMap { listOf(it) }
setOf(1, 2).toIntArray().size
setOf(1, 2).chunked(1)
setOf(1, 2).zip(listOf(3, 4))
setOf(1, 2).withIndex().count()
(1..5).average()
(1..5).last()
(1..5).contains(3)
(1..5).chunked(2)
(1..5).windowed(2)
(1..5).fold(1) { a, x -> a * x }
(1..5).reduce { a, x -> a * x }
(1..5).find { it > 2 }
(1..5).firstOrNull { it > 9 }
(1..5).associateWith { it }.size
(1..5).groupBy { it % 2 }.size
(1..5).flatMap { listOf(it) }
(1..5).zip(2..6)
(1..5).take(2)
(1..5).drop(2)
(1..5).withIndex().count()
(1..5).partition { it > 2 }
(1..5).max()
(1..5).maxOf { -it }
(1..5).toString()
(1..5) == (1..5)
(1..5).sortedDescending()
(1..5).mapIndexed { i, x -> i * x }
(1..5).mapNotNull { if (it > 3) it else null }
(1..5).toMutableList()
IntRange(1, 3).toList()
('a'..'c').contains('b')
mapOf("a" to null)["a"]
mapOf("a" to null).containsKey("a")
mapOf("a" to null).getOrDefault("a", null)
mapOf<String?, Int>(null to 1)[null]
setOf<Int?>(null, 1).size
(1..5 step 0).toList()
setOf(1, 2).first()
setOf(1, 2).joinToString("-") { "$it" }
mapOf(1 to 2).keys.first()
mapOf(1 to 2).keys.joinToString()
mapOf(1 to 2).values.max()
mapOf(1 to 2).minByOrNull { it.value }?.key
mapOf(1 to 2).entries.maxByOrNull { it.value }?.key
mapOf(1 to 2).toMutableMap().apply { putAll(mapOf(3 to 4)) }.size
mapOf(1 to 2).toMutableMap().also { it += 3 to 4 }.size
```

## Completion note
- Date: 2026-12-25
- Summary: a collection function has one `inline` body over `Iterable<T>` (`stdlib/src/kotlin/collections/Iterables.kt`). After inlining, the variable of the parameter takes the static type of its argument (`IterableSources`, `ReturnableBlocks`), and `ForLoopsLowering` writes the loop for it: a slice, the Go map of a set or a map view (no copy), a counted loop for a range, `Iterator()` only for an `Iterable` value. A list keeps an own form where an index or `len` gives better Go. A `Set` is accepted where an `Iterable` value is expected (`rt.SetIterable`). `contains`, `==`, `toString`, `withIndex` work on a range and on a local `val` of one.
- Probes: 73 of 76 compile and give the JVM result, normal and `--prod`, apart from the random order of a set or map (D14). Rejected with a diagnostic, as documented: `mapOf<String?, Int>(null to 1)`, `setOf<Int?>(null, 1)` (nullable key), `1..5 step 0` (compile error here, exception on the JVM).
- Build time (`gokt-jvm build --no-cache`, valid start-up cache, alternating, median): `hello` 4.13 s -> 4.35 s (10 runs, +5 %), `nats-gokt` 10.16 s -> 10.45 s (5 runs, +3 %). It rises; it does not fall. Measured before the last two small compiler fixes (type parameter bounds, branches of a `MutableList`). Generated Go of `nats-gokt`: 6717 -> 6706 lines without `//line`. Stdlib: 2276 -> 2360 functions.
- Goldens, new: `set_collection_functions`, `map_view_functions`, `range_collection_functions`, `range_text_and_equality`, `iterable_set_values`, `collection_empty_and_exits`, `collection_functions_initializers`, `bounded_collection_receivers`, `collection_receiver_expressions`, `range_parameter_collection_unsupported`. Removed, as the code compiles now: `iterators_unsupported`, `range_variable_collection_unsupported`. Corrected: `iterable_everyday_calls.out` line 29 (`any()` does not call `next()`; the JVM prints 0).
- Fixed on the way: endless loop for a range that ends at `UInt.MAX_VALUE`; internal error for `step Int.MAX_VALUE`; `%x` / `%X` / `%o` of a literal `null` gave Go that does not compile; a `MutableList` from `try` or `return@run` as the receiver of a list function gave Go that does not compile; `WiderElementLowering` reports with the file.
- Deviations from ticket/spec: the decision is ADR-0064, which amends ADR-0021. A `Set` is still no `Collection` value (ADR-0004).
- Findings, not part of this ticket: a range literal given to an `Iterable<Int>` parameter of a function that is not inline is rejected with a poor text; a receiver of a type parameter bounded by `Collection` / `Iterable` is rejected; a chain from `m.values` / `m.entries` is not fused; `asIterable`, `sumOf` with `ULong`, `sum()` of `UInt` / `Float` are missing for lists too (P-498).
- Verification: `:compiler:backend:test`, `:compiler:driver:test`, `checkStdlib` green; full `goldenTest` (2026-12-25): 857 passed, 23 failed: 20 where `total += 1` is `total++` now (or one temporary less), refreshed after reading the diffs; `coroutines_papercuts` depends on timing under load and passes alone with unchanged Go; two found a regression of `replaceFirstChar { it.uppercase() }` (Go that does not compile), fixed in `ReturnableBlocks.retypeBlock`. All 23 pass by case. Review by the sentinel: 200 probe lines against JVM Kotlin, normal and `--prod`; the only difference beyond the 64-bit `Int` is that `zip` asks its argument for the iterator first.
