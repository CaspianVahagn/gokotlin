# P-500 · `String` as a sequence of `Char`: `map`, `filter`, `getOrNull`, `firstOrNull`, ...

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | P-497 (character functions), P-516 |
| Route | scout |
| Spec | docs/dialect.md; `docs/research/2026-12-stdlib-audit/README.md` |

Decided by the owner on 2026-12-25: ADR-0061 sections 1 and 6.

## Goal
The `CharSequence` functions that take or give characters exist, and the plain text functions with `ignoreCase` and ranges.

Research: `docs/research/2026-12-stdlib-audit/adr-strings.md` (table: bytes or characters for every function; A1, A2). The text functions (`ignoreCase`, `split(limit)`, `toBoolean`, `isNullOrEmpty`, `removeSurrounding`, ...) do not need P-497 or P-516: they go first.

## Scope
- note: `limit = 0` means no limit in Kotlin, `strings.SplitN(s, d, 0)` is nil
- in: `docs/dialect.md:649` says `split(vararg)` is missing; it exists since P-114
- in: the probes. Functions that visit characters (`map`, `filter`, `fold`, `zip`, `chunked`, `reversed`, `partition`) walk code points, like `for (c in s)`; functions with an index (`getOrNull(i)`, `substring(range)`, `indexOfFirst`, `removeRange`) count bytes (D7, ADR-0020). The table in `docs/dialect.md` says for each which one it is
- in: `ignoreCase` parameters (`strings.EqualFold` where it fits), `split(..., limit = n)`, `lines` / `lineSequence`, `toBoolean*`, `toByte*` / `toShort*` / `toUInt*`, `isNullOrEmpty` / `isNullOrBlank`, `removeSurrounding`
- out: `Regex` (P-515), `format` (P-504), `take` / `drop` (P-516)

## Acceptance criteria
- [ ] The probes below give the result of JVM Kotlin (`docs/research/2026-12-stdlib-audit/audit.py`), except where the ticket names a documented difference; a golden holds them, with empty input, the failing case and its exception
- [ ] Generated Go is readable: inline loops or a `slices` / `maps` / `strings` call, no leftover calls of inlined functions, no reflection
- [ ] `docs/dialect.md` tables, `not-supported.md` and the guide pages of the docs site list what exists now
- [ ] Docs site pages brought up to date, limits that no longer hold removed, examples run (owner request 2026-12-25): `../gokotlinDocs/src/content/docs/guide/strings.mdx`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Probes that fail with 0.19.0-alpha (112)
```kotlin
"abc".getOrNull(5)
"abc".getOrNull(1)
"abc".firstOrNull()
"".firstOrNull()
"abc".lastOrNull()
"abc".single()
"a".single()
"abc".first { it > 'a' }
"abc".firstOrNull { it > 'x' }
"abc".elementAt(1)
"abc".elementAtOrNull(9)
"abc".getOrElse(9) { '?' }
"a,b,c".split(",", limit = 2)
"a,b,c".split(',', limit = 2)
"aXbxc".split("x", ignoreCase = true)
"a\nb".lineSequence().toList()
"ABC".startsWith("ab", ignoreCase = true)
"ABC".endsWith("bc", ignoreCase = true)
"ABC".contains("b", ignoreCase = true)
"ABC".indexOf("b", ignoreCase = true)
"abcabc".indexOfFirst { it == 'c' }
"abcabc".indexOfLast { it == 'c' }
"abcabc".indexOfAny(charArrayOf('c', 'b'))
"abcabc".indexOfAny(listOf("ca", "bc"))
"aBc".replace("b", "X", ignoreCase = true)
"abab".replaceFirst("a", "X")
"abab".replaceFirst('a', 'X')
"hello".replaceRange(1, 3, "XY")
"hello".replaceRange(1..2, "XY")
"hello".removeRange(1, 3)
"hello".removeRange(1..2)
"hello".replaceBefore("l", "X")
"hello".replaceAfter("l", "X")
"hello".replaceAfterLast("l", "X")
"hello".replaceBeforeLast("l", "X")
"abcdef".substring(1..3)
"abcdef".slice(1..3)
"abcdef".slice(listOf(0, 2))
"abcdef".subSequence(1, 3)
"abcdef".takeWhile { it < 'c' }
"abcdef".dropWhile { it < 'c' }
"abcdef".takeLastWhile { it > 'c' }
"abcdef".dropLastWhile { it > 'c' }
"abcdef".filter { it > 'c' }
"abcdef".filterNot { it > 'c' }
"abcdef".filterIndexed { i, _ -> i % 2 == 0 }
"abc".map { it.code }
"abc".map { it.uppercaseChar() }
"abc".mapIndexed { i, c -> "$i$c" }
"abc".flatMap { listOf(it, it) }
"abc".forEachIndexed { i, c -> print("$i$c ") }
"abc".any()
"abca".count()
"abc".sumOf { it.code }
"abc".fold("") { a, c -> c + a }
"abc".foldIndexed(0) { i, a, c -> a + i * c.code }
"abc".reduce { a, c -> if (a > c) a else c }
"abc".maxOrNull()
"abc".max()
"abc".min()
"abc".maxByOrNull { it.code }
"abcdef".partition { it > 'c' }
"abcdef".chunked(4)
"abcdef".chunked(2) { it.toString() + "!" }
"abcd".windowed(2)
"abcd".windowed(3, 2, partialWindows = true)
"abc".zip("xyz")
"abc".zip("xyz") { a, b -> "$a$b" }
"abcd".zipWithNext()
"abc".withIndex().map { "${it.index}${it.value}" }
"abca".groupBy { it }.size
"abca".toSet().size
"abca".toMutableList()
"abc".toCharArray().concatToString()
"abc".asSequence().toList()
"abc".asIterable().toList()
"abca".associateWith { it.code }.size
"abca".associateBy { it }.size
"abca".associate { it to 1 }.size
"abca".groupingBy { it }.eachCount()['a']
"abc".indices
"abc".lastIndex
(null as String?).isNullOrEmpty()
(" " as String?).isNullOrBlank()
"abc".equals("ABC", ignoreCase = true)
"abc".equals("abc")
"abc".compareTo("ABD", ignoreCase = true)
"abc".contentEquals("abc")
"abc".commonPrefixWith("abd")
"xbc".commonSuffixWith("abc")
"abc".regionMatches(1, "xbc", 1, 2)
"true".toBoolean()
"TRUE".toBoolean()
"yes".toBooleanStrictOrNull()
"true".toBooleanStrict()
"12".toByte()
"300".toByteOrNull()
"12".toShort()
"12".toUInt()
"abc".toByteArray(Charsets.UTF_8).size
"abc".toCollection(mutableListOf()).size
"abc".onEach { print(it) }
"abcdef".elementAtOrElse(9) { 'z' }
"abc".scan(0) { a, c -> a + c.code }
"abc".runningFold("") { a, c -> a + c }
"abc".find { it == 'b' }
"abc".findLast { it < 'c' }
"abc".last { it < 'c' }
"abc".lastOrNull { it > 'x' }
run { var s = ""; for (c in "abc") s = c + s; s }
"abc".lastIndexOf("", 1)
"abc".lastIndexOf("c", 1)
```

## Completion note
- Part 1 (2026-12-25): the text functions. Done: `ignoreCase` of `startsWith`, `endsWith`, `contains`, `indexOf`, `lastIndexOf`, `replace`, `replaceFirst`, `equals`, `compareTo`, `contentEquals`; `split(limit)` and `split(vararg, ignoreCase, limit)`; `lineSequence`; `indexOfAny`; `substring(range)`, `slice(range / indices)`, `subSequence`, `removeRange`, `replaceRange`, `lastIndex`; `replaceBefore` / `After` / `BeforeLast` / `AfterLast`, `removeSurrounding`, `isNullOrEmpty`, `isNullOrBlank`, `commonPrefixWith`, `commonSuffixWith`, `regionMatches`, `equals(other)`; `toBoolean*`, `toByte*`, `toShort*`, `toUByte*`, `toUShort*`, `toUInt*`. `count()`, `chunked`, `windowed` came with P-516, `mapNotNull` and `concatToString` with P-501 / P-517. Code: `kotlin/text/TextFunctions.kt`, `rt/strutil/{fold,ranges,parse}.go`, `IrToGo.textOfRange`; golden `string_text_functions` (output of JVM Kotlin).
- Left for part 2: the character functions (`getOrNull`, `getOrElse`, `elementAt*`, `firstOrNull`, `lastOrNull`, `single`, `first { }`, `last { }`, `find`, `findLast`, `indexOfFirst`, `indexOfLast`, `takeWhile`, `dropWhile`, `takeLastWhile`, `dropLastWhile`, `filter*`, `map`, `mapIndexed`, `flatMap`, `forEachIndexed`, `onEach`, `any()`, `sumOf`, `fold*`, `scan`, `runningFold`, `reduce`, `max*`, `min`, `partition`, `zip*`, `withIndex`, `groupBy`, `groupingBy`, `associate*`, `toSet`, `toMutableList`, `toCollection`, `asSequence`, `asIterable`). Also open: `toByteArray(Charsets.UTF_8)` (Q496). `println(s.indices)` stays unsupported (a range is no value, P-123).
- Probes: 52 of 112 give the JVM result, none another result.
- Part 2 (2026-12-26): the character functions (`text/CharFunctions.kt`): functions that visit characters are the `Iterable` body over the marker `walkChars()`, written as `for _, c := range s`; the ones with an index count bytes; `filter`, `takeWhile` and their relatives give a `String`. `DestructuringCascade` also drops the `componentN` ambiguity of a failed call. Golden `string_char_functions`. 110 of 112 probes give the JVM result; `"abc".indices` as a value (ADR-0021) and `Charsets` (Q496) are rejected with a diagnostic. `withIndex`, `zip`, `asSequence` of a string go over a list of its characters.
- Verification: JVM Kotlin comparison of the golden programs, normal and `--prod`; `:compiler:backend:test`, `:compiler:driver:test`, `:compiler:frontend-bridge:test`, `:stdlib:checkStdlib`, 324 related golden cases (the changed ones rewritten: array and vararg loops are `range` loops and `slices` / `strings` calls now), `go vet` / `go test` of `rt`: pass. `collection_changing` differs on this branch before the change as well (fixed on master by ccdba589). Full gate: not run here.
