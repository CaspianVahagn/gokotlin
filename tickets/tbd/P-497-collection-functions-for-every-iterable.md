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
