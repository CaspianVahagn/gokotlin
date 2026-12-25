# P-500 · `String` as a sequence of `Char`: `map`, `filter`, `getOrNull`, `firstOrNull`, ...

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | P-497 |
| Route | scout |
| Spec | docs/dialect.md; `docs/research/2026-12-stdlib-audit/README.md` |

**Not before the owner has decided** on the ADR questions of the research (`docs/research/2026-12-stdlib-audit/`, owner 2026-12-25): no implementation and no experiment that contradicts an ADR.

## Goal
The `CharSequence` functions that take or give characters exist, and the plain text functions with `ignoreCase` and ranges.

Research: `docs/research/2026-12-stdlib-audit/adr-strings.md` (table: bytes or characters for every function; A1, A2). The text functions (`ignoreCase`, `split(limit)`, `toBoolean`, `isNullOrEmpty`, `removeSurrounding`, ...) need no decision and not P-497: they go first.

## Scope
- note: `limit = 0` means no limit in Kotlin, `strings.SplitN(s, d, 0)` is nil
- in: `docs/dialect.md:649` says `split(vararg)` is missing; it exists since P-114
- in: the probes. Functions that visit characters (`map`, `filter`, `fold`, `zip`, `chunked`, `reversed`, `partition`) walk code points, like `for (c in s)`; functions with an index (`getOrNull(i)`, `substring(range)`, `indexOfFirst`, `removeRange`) count bytes (D7, ADR-0020). The table in `docs/dialect.md` says for each which one it is
- in: `ignoreCase` parameters (`strings.EqualFold` where it fits), `split(..., limit = n)`, `lines` / `lineSequence`, `toBoolean*`, `toByte*` / `toShort*` / `toUInt*`, `isNullOrEmpty` / `isNullOrBlank`, `removeSurrounding`
- out: `Regex`, `format` (P-504)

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
