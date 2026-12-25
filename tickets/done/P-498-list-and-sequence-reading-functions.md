# P-498 · Missing reading functions of `List` and `Sequence`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | P-497 |
| Route | scout |
| Spec | docs/dialect.md; `docs/research/2026-12-stdlib-audit/README.md` |

Decided by the owner on 2026-12-25: ADR-0021 and ADR-0023, amendments.

## Goal
The usual read-only collection functions exist.

## Scope
- in: `getOrNull` and `zipWithNext` also of arrays (PH-014, PH-017 of gokt-physics)
- in: the functions of the probes for every receiver of P-497, and their obvious siblings (`...OrNull`, `...Indexed`, `...To`, `...By`)
- in: `joinToString` with `limit` / `truncated`; `windowed(size, step, partialWindows) { }`; `chunked(n) { }`; `sum` / `average` of every number type; `groupingBy` with `eachCount`, `fold`, `reduce`, `aggregate`; `toMap()`
- in: `sortedBy { }` with a nullable key: see P-502
- in: `filterIsInstance`, `isNullOrEmpty`, `orEmpty` of a `null` literal

## Acceptance criteria
- [ ] The probes below give the result of JVM Kotlin (`docs/research/2026-12-stdlib-audit/audit.py`), except where the ticket names a documented difference; a golden holds them, with empty input, the failing case and its exception
- [ ] Generated Go is readable: inline loops or a `slices` / `maps` / `strings` call, no leftover calls of inlined functions, no reflection
- [ ] `docs/dialect.md` tables, `not-supported.md` and the guide pages of the docs site list what exists now
- [ ] Docs site pages brought up to date, limits that no longer hold removed, examples run (owner request 2026-12-25): `../gokotlinDocs/src/content/docs/guide/collections.mdx`, `../gokotlinDocs/src/content/docs/guide/sequences.mdx`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Probes that fail with 0.19.0-alpha (92)
```kotlin
String(charArrayOf('a', 'b'))
listOf(1, 2, 3).asReversed()
listOf(1, 2).singleOrNull()
listOf(1).singleOrNull()
listOf(1, 2).singleOrNull { it > 1 }
listOf(1, 2, 3).elementAt(1)
listOf(1, 2, 3).elementAt(9)
listOf(1, 2, 3).elementAtOrNull(9)
listOf(1, 2, 3).elementAtOrElse(9) { -1 }
listOf(1, 2, 3).getOrElse(9) { it }
listOf(1, 2, 3).findLast { it > 1 }
listOf(1, 2, 3).firstNotNullOf { if (it > 1) "x$it" else null }
listOf(1, 2, 3).firstNotNullOfOrNull { if (it > 5) "x$it" else null }
listOf(1, 2, 1).indexOfLast { it == 1 }
(null as List<Int>?).isNullOrEmpty()
(null as List<Int>?).orEmpty()
listOf(1, 2, 3).mapIndexedNotNull { i, x -> if (i > 0) x else null }
listOf(1, 2).flatMapIndexed { i, x -> listOf(i, x) }
listOf<Any>(1, "a", 2).filterIsInstance<Int>()
listOf<Any>(1, "a", 2).filterIsInstance<String>()
listOf(1, 2, 3).dropWhile { it < 3 }
listOf(1, 2, 3).takeLastWhile { it > 1 }
listOf(1, 2, 3).dropLastWhile { it > 1 }
listOf(1, 2, 3).slice(0..1)
listOf(1, 2, 3).slice(listOf(2, 0))
listOf("a", "bb", "c").distinctBy { it.length }
listOf(1, 2, 3).chunked(2) { it.sum() }
listOf(1, 2, 3).windowed(2, 2, true)
listOf(1, 2, 3).windowed(2) { it.sum() }
listOf(1, 2, 3).zipWithNext()
listOf(1, 2, 3).zipWithNext { a, b -> b - a }
listOf("a", "bb").minOfOrNull { it.length }
listOf(1, 2, 3).foldRight(10) { x, a -> a - x }
listOf(1, 2, 3).foldIndexed(0) { i, a, x -> a + i * x }
listOf(1, 2, 3).reduceRight { x, a -> a - x }
listOf(1, 2, 3).reduceIndexed { i, a, x -> a + i * x }
listOf(1, 2, 3).scan(0) { a, x -> a + x }
listOf(1, 2, 3).runningFold(0) { a, x -> a + x }
listOf(1, 2, 3).runningReduce { a, x -> a + x }
listOf(1, 2, 3).groupBy({ it % 2 }, { "v$it" })[1]
listOf(1, 2, 3).groupingBy { it % 2 }.eachCount()[1]
listOf(1, 2, 3).groupingBy { it % 2 }.fold(0) { a, x -> a + x }[1]
listOf(1, 2, 3).groupingBy { it % 2 }.reduce { _, a, x -> a + x }[1]
listOf(1, 2).associateBy({ "k$it" }, { it * 2 })["k2"]
listOf(1 to "a").toMap()[1]
listOf(1, 2, 3).joinToString("-", "<", ">", 2, "...") { "n$it" }
listOf(1, 2, 3).joinTo(StringBuilder(), "+").toString()
listOf(1, 2).plusElement(3)
listOf(1, 2).minusElement(1)
listOf(1, 2).toHashSet().size
listOf(1, 2).toCollection(mutableListOf(0))
listOf(1, 2).asIterable().toList()
listOf(1, 2).union(listOf(2, 3)).size
listOf(1, 2).intersect(listOf(2, 3)).size
listOf(1, 2).subtract(listOf(2, 3)).size
listOf(1, 2, 3).onEachIndexed { i, _ -> print(i) }
listOf(1, 2, 3).binarySearch(2)
listOf(1, 2, 3).binarySearch(9)
listOf(1, 2, 3).binarySearchBy(2) { it }
listOf(1, 2, 3).iterator().next()
listOf(1, 2, 3).listIterator().next()
listOf(1, 2, 3).listIterator(3).previous()
listOf(1, null).requireNoNulls()
listOf(3, 1).mapTo(mutableListOf(0)) { it }
listOf(3, 1).filterTo(mutableListOf(0)) { it > 1 }
listOf(1, 2, 3).sumOf { it.toUInt() }
listOfNotNull(1, null, 2)
listOfNotNull(null as Int?)
listOf("b" to 1, "a" to 2).toMap().toList()
Triple(1, "a", null).hashCode()
listOf(1, 2, 3).windowed(2, 5)
listOf(1, 2, 3, 4, 5).windowed(2, 3)
listOf(1.toByte(), 2.toByte()).sum()
listOf(1, 2, 3).joinToString(limit = 2)
listOf(1, 2, 3).joinToString(limit = 0)
Double.NaN.equals(Double.NaN)
listOf(1.5f, 2.5f).sum()
listOf(1.5f, 2.5f).average()
listOf(0.1f, 0.2f).sum()
listOf(null, null).size
listOf("a" to null)
Pair(1, null)
sequenceOf(1, 2).plus(3).toList()
sequenceOf(1, 2, 3).windowed(2).toList()
sequenceOf(1, 2, 3).zipWithNext().toList()
sequenceOf(1, 2).flatMap { listOf(it, it) }.toList()
sequenceOf(1, 2).groupBy { it % 2 }.size
sequenceOf(1, 2).associateWith { it }.size
sequenceOf(1, 2).scan(0) { a, x -> a + x }.toList()
sequenceOf(1, 2).partition { it > 1 }
sequenceOf(1, 2).asIterable().toList()
sequenceOf(5, 6).withIndex().map { (i, x) -> i * x }.toList()
```

## Completion note
- Date: 2026-12-25
- Summary: the reading functions of the probes and their siblings for every receiver of P-497 (`stdlib/src/kotlin/collections/Iterables.kt`, new `ListReads.kt` and `Grouping.kt`), lazy and terminal functions of `Sequence` (`sequences/Sequences.kt`, `rt/seq.go`), `getOrNull` and `zipWithNext` of arrays, read-only iterators (`rt/cursor.go`, `rt/grouping.go`). Goldens `list_reading_functions`, `sequence_reading_functions`.
- Deviations from ticket/spec: `elementAt` out of range throws `IndexOutOfBoundsException` (JVM: `ArrayIndexOutOfBoundsException`); `slice` out of range has Go's message; `sequenceOf().asIterable()` stays refused; a lambda of `chunked` / `windowed` is given a new list; `singleOrNull` of a sequence may run one more `onEach` action (push instead of pull); `asReversed` of a `List` is a copy.
- Findings / open questions added to docs/open-questions.md: none
- Verification: 91 probes compared with JVM Kotlin, dev and `--prod`; `:compiler:backend:test`, `:compiler:driver:test`, `checkStdlib`; `rt` gofmt, vet, test; golden and debug cases that use collections, iterators, sequences, maps or `equals`, and those with mutable lists or `for` loops (548). `for` over a Go slice field needed a change in `GoSliceFieldLowering` (the loop now resolves to `MutableList.iterator()`). Docs site sources edited, not published.
