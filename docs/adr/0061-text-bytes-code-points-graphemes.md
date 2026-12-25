# 0061 · Text: byte indexes, counts in code points, graphemes by name

## Status

Accepted (owner decisions 2026-12-25; research `docs/research/2026-12-stdlib-audit/strings-model.md`). Implemented: the counts of section 1 (P-516), `toCodePoints` (P-517), the builder (P-501), UTF-16 offsets (P-519); `CodePoint` (P-518, probe E4 passed), graphemes (P-520, E3 below); not yet: the character functions (P-500 part 2). Amends ADR-0020, D7 and Q371.

## Date

2026-12-25

## Context

`String` is a Go `string` (D7). Every index is a byte index and `s[i]` is the code point that starts there (ADR-0020). ADR-0020 says nothing about an argument that is a *number of characters*. `take(n)` counts bytes (Q371), `padStart(n)` counts code points (Q81), so `s.first() + s.drop(1)` is broken UTF-8 for `"été"`. Tickets P-500, P-501, P-504 wait for this. Sources: [strings-model.md](../research/2026-12-stdlib-audit/strings-model.md), [adr-strings.md](../research/2026-12-stdlib-audit/adr-strings.md) (A1 to A5), web pages linked at their place. No code was run for this ADR: **every Go fragment and result below is derived by reading**, not measured.

Five texts, four units (`"a?b"` is `a`, one invalid byte `0xC3`, `b`):

| Text | bytes `length` | code points `count()` | UTF-16 `utf16Length()` | graphemes `graphemeCount()` |
|---|---|---|---|---|
| `"é"` as U+00E9 | 2 | 1 | 1 | 1 |
| `"é"` as `e` + U+0301 | 3 | 2 | 2 | 1 |
| flag 🇩🇪 | 8 | 2 | 4 | 1 |
| family 👨‍👩‍👧‍👦 (4 people, 3 joiners) | 25 | 7 | 11 | 1 |
| `"a?b"`, broken UTF-8 | 3 | 3 (`a`, U+FFFD, `b`) | 3 | 3 |

## Decision

### 1. An index counts bytes, a number of characters counts code points

A function that takes a *number* never cuts a code point. A function that takes an *index* or a range is the byte tool: `substring`, `removeRange`, `setLength` can still cut one, as today.

| Function | Unit | Today | Change |
|---|---|---|---|
| `take(n)`, `drop(n)`, `takeLast(n)`, `dropLast(n)` | **code points** | bytes | **breaking** for non-ASCII text |
| `chunked(n)`, `windowed(n, step)` | code points, `step` too | missing | new |
| `padStart(n)`, `padEnd(n)` | code points | same | none |
| `count()`, `count { }` | code points | `count()` missing | new; `count() == length` holds only for ASCII |
| `first()`, `last()`, `reversed()`, `random()` | code points | `random` missing | new: `random`, each code point equally likely |
| `getOrNull(i)`, `elementAt(i)`, `getOrElse(i)` | byte index, gives a `Char` | missing | new; U+FFFD inside a character, as `s[i]` |
| `mapIndexed`, `forEachIndexed`, `withIndex`, `filterIndexed`, `foldIndexed` | index = byte where the character starts | missing | new, Q1 |
| `indexOf`, `indexOfFirst`, `substring`, `slice(range)`, `removeRange`, `replaceRange` | byte index | partly there | none |
| `sb[i]`, `sb.insert(i, x)`, `sb.delete(a, b)`, `sb.setLength(n)` | byte index | partly there | new parts as `substring` |
| `sb.setCharAt(i, c)`, `sb[i] = c`, `sb.deleteCharAt(i)` | byte index, whole character | missing | new, Q2 |

A `CharSequence` in user code is not supported (Q1051), so the same functions on a `StringBuilder` are those of `sb.toString()`.

- **What breaks:** `s.take(s.indexOf(x))`, `s.drop(prefix.length)`, `s.take(s.length - 1)`. They are right on the JVM, right for ASCII, and wrong after this change for other text. The right form is `substring`.
- **Message (decided):** a warning when the argument of the four functions is, in the IR, directly an `indexOf`-like call or a `String.length`, also plus or minus a constant: ``take counts characters, `length` counts bytes: use substring(0, n)``. A value that went through a variable is not found.
- **CHANGELOG:** "**Breaking** `String.take`, `drop`, `takeLast`, `dropLast` count code points, not bytes. ASCII text is unchanged. For a byte position use `substring`." Q371 leaves the won't-fix list. Alpha: no migration phase.

> **Decided, Q1: the `i` of `s.mapIndexed { i, c -> }` is the byte index.** Reason: byte index; then `s[i] == c` and `s.substring(0, i)` are right and the Go is `for i, c := range s`. Price: `i % 2` and `other[i]` of a parallel list are wrong for non-ASCII text; there one writes `s.toCodePoints().mapIndexed`.

> **Decided, Q2: `deleteCharAt(i)` with an `i` inside a character removes that character, `setCharAt(i, c)` throws.** Reason: `deleteCharAt` removes the character that contains byte `i`, so `sb.deleteCharAt(sb.length - 1)` works for every text; `setCharAt` throws `IllegalArgumentException`. Price: two rules instead of one.

### 2. `Char` is the code point; `CodePoint` is at most another name for it

Our `Char` is a Go `rune` and holds U+0000 to U+10FFFF. Kotlin 2.5 needs `CodePoint` because a JVM `Char` is one UTF-16 unit. (`Char.MAX_VALUE` is `'\uFFFF'` here as in Kotlin, although a `Char` can be larger. It stays, documented.)

| | (a) no `CodePoint` | (b) `typealias CodePoint = Char` | (c) own `value class CodePoint(val code: Int)` |
|---|---|---|---|
| Go type | `rune` | `rune` | a second named type over `int`; `[]rune` is no view of it |
| `isLetter()`, `code`, `'a'..'z'`, `in`, `when` | those of `Char` | the same | a second copy of each, conversion at every border |
| Source written for 2.5 | does not compile | compiles, if it uses the names we offer | compiles |
| Source written here, moved to the JVM | uses `Char`, wrong above U+FFFF | may mix `Char` and `CodePoint`, then an error there | compiles |
| Not possible | - | overloads `f(Char)` and `f(CodePoint)`, `is Char` against `is CodePoint` | - |
| At the move to 2.5 (P-514) | nothing | nothing, or replace the alias later | nothing |

**Package.** Our stdlib is our own source, compiled as the stdlib (`Session.kt`, `stdlibCompilation`); the IDE model uses it too and has no `kotlin-stdlib` on its class path (ADR-0010). So a newer compiler does **not** bring `kotlin.text.unicode` with it, and nothing collides. It also means that P-514 gives us none of these functions.

> **Decided, Q3: `typealias CodePoint = Char` in `kotlin.text.unicode`, if experiment E4 shows that it works; else no `CodePoint`.** Reason: (b) in `kotlin.text.unicode`, only names whose meaning survives: `CodePoint`, `CodePoint(code)`, `toCodePoint()`, `CodePointRange`, `codePointAt`, `codePointBefore`, `codePointCount`, `offsetByCodePoints`, `asCodePointSequence()` (a `Sequence<Char>`), `forEachCodePoint { }`, `lowercaseCodePoint`, `uppercaseCodePoint`, `appendCodePoint`, `insertCodePointAt`, `setCodePointAt`, `deleteCodePointAt`, `ExperimentalUnicodeApi`. What is only ours goes to `gokotlin.text`. Price: the type system does not tell `Char` and `CodePoint` apart, and the API is experimental, so names can still change.

- **Left out, so that it is a compile error and not silently wrong:** `CodePoint.size`, `isBasic`, `isSupplementary`, `toSurrogatePair`, `fromSurrogatePair`. In 2.5 `size` is the number of UTF-16 units; the usual loop `i += cp.size` needs *our* unit, bytes, and even then steps wrongly over a broken byte (U+FFFD has 3 bytes, the broken byte 1). `offsetByCodePoints` is the safe step.
- Exceptions follow Kotlin (ADR-0059): `CodePoint(0x110000)` throws `IllegalArgumentException`, `codePointCount(a, b)` out of range `IndexOutOfBoundsException`.

### 3. The code point view: `s.toCodePoints()`

For algorithms by position: `cps.size`, `cps[i]`, `slice`, `take`, `indexOf`, `reversed`, with O(1) access.

| | (a) `List<Char>`, Go `[]rune` | (b) a named type `CodePoints` over `[]rune` | (c) a struct with the text and offsets |
|---|---|---|---|
| Members | every `List` function, no new code | each has to be written | each has to be written |
| `==`, map key | by content; a `List` key works (hashed, ADR-0043) | to be generated | to be written |
| Passing to Go's `[]rune` | direct | conversion | copy |
| `println(cps)` | `[a, b]` | the text | the text |
| Broken UTF-8 | U+FFFD, bytes lost | same | can keep the bytes |

> **Decided, Q4: `toCodePoints()` is a `List<Char>`.** Reason: (a). It is Go's own form, needs no type, and never turns into a `String` by itself. This differs from `strings-model.md` item 3, which proposes a `CodePoints` value with `toString()` back. Price: `"$cps"` prints a list; the way back is `cps.concatToString()` (new for `List<Char>`, Go `string(cps)`).

It is read-only as every `List`. To change it use `s.toCharArray()`, the same `[]rune` as a mutable array.

| Exists today | Becomes |
|---|---|
| `s.toList()` | stays (Kotlin); same content as `toCodePoints()` |
| `s.runes()` (`List<Char>`, `[]rune(s)`) | `toCodePoints()` |
| `s.runeCount()` | `count()`, `codePointCount()` |
| `s.codePoints()` (`List<Int>`, `gokotlin.text`) | goes; `toCodePoints().map { it.code }` |
| `s.codePointAt(i): Int`, `codePointCount(a, b)` (`gokotlin.text`) | move to `kotlin.text.unicode`; `codePointAt` gives a `CodePoint`, so `.code` is needed |

> **Decided, Q5: `runes()` and `runeCount()` stay, `codePoints()` goes.** Reason: remove `codePoints()` and the two moved ones, keep `runes()` and `runeCount()` (they are named in D7 and in the docs, and are the words a Go reader looks for). Price: two names for one thing.

### 4. Graphemes: `gokotlin.text`, tables of their own

`graphemes(): Sequence<String>` (slices of the text, no copy), `graphemeCount()`, `takeGraphemes(n)`, `dropGraphemes(n)`, `takeLastGraphemes(n)`, `dropLastGraphemes(n)`, and `graphemeBoundaryBefore(index)` / `graphemeBoundaryAfter(index)` with byte indexes, for a cursor and backspace. They are *extended grapheme clusters* of [UAX #29](https://www.unicode.org/reports/tr29/), without language rules. A negative `n` throws as in `take`.

**What others do.** Swift: `Character` is a grapheme, `count` is O(n), other units are views ([Swift](https://docs.swift.org/swift-book/documentation/the-swift-programming-language/stringsandcharacters/)). Rust: not in the standard library; the crate `unicode-segmentation` offers `graphemes(true)` and `grapheme_indices` with byte offsets ([Rust](https://docs.rs/unicode-segmentation/latest/unicode_segmentation/trait.UnicodeSegmentation.html)). Java: `BreakIterator` conforms to extended grapheme clusters, and `Pattern` has `\X` and `\b{g}` ([BreakIterator](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/text/BreakIterator.html), [Pattern](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/util/regex/Pattern.html)). Kotlin 2.5: nothing in `kotlin.text.unicode` ([Kotlin](https://kotlinlang.org/api/core/kotlin-stdlib/kotlin.text.unicode/)). Go: nothing in the standard library.

| Source | License, state | Unicode | Tables | API | UAX #29 tests |
|---|---|---|---|---|---|
| Own package `rt/grapheme`, or an own Go module (one more tag and `go.mod` line per release, ADR-0037) | data: Unicode license; we update it yearly | our choice (18.0 is current) | own; the two below show the size to expect | what we need | we run the official file |
| [`rivo/uniseg`](https://pkg.go.dev/github.com/rivo/uniseg) | MIT; last tag v0.4.7 of 2024-02; newer commits untagged | tag 15.0, without rule GB9c; untagged 2026-11: 18.0 | tag: 1902 ranges of three `int` (about 45 KB, computed); cluster calls also return the width, so they need the width tables | cluster, rest, width, state; also words, lines | yes, generated test cases |
| [`clipperhouse/uax29/v2`](https://pkg.go.dev/github.com/clipperhouse/uax29/v2/graphemes) | MIT; v2.7.0 of 2026-02 is the newest | 17.0 | 61,760 bytes (comment in `trie.go`) | iterator with byte positions, `string` and `[]byte` | yes, 766 cases; invalid UTF-8 is "undefined behavior", no panic |
| [`apparentlymart/go-textseg`](https://pkg.go.dev/github.com/apparentlymart/go-textseg/v17/textseg) | MIT; v17.0.1 of 2026-07; the major version is the Unicode version | 17 (from the version number) | not looked up | split function on `[]byte` only | not stated on its page |
| [`golang.org/x/text`](https://pkg.go.dev/golang.org/x/text) | BSD-3; maintained by Go | 17 with Go 1.27, 15 before | - | **no graphemes**; the request [#14820](https://github.com/golang/go/issues/14820) is open since 2016. `norm.Iter` is only an approximation | - |

UAX #29 revision 49 (Unicode 18.0) changed rule GB9c, so a table from 17.0 cannot just be relabelled. Speed: the README of `uax29` claims 245 MB/s against 17 MB/s for `uniseg` on mixed text (its own benchmark, not checked).

> **Decided, Q6: own tables in `rt/grapheme`; the last of the text tickets.** Reason: own package `rt/grapheme`: a generator in `rt` that is run by hand, generated tables, the official `GraphemeBreakTest.txt` as test. It keeps "no third-party dependency in `rt`", no program gets a new `go.mod` line, and invalid UTF-8 has a defined result. Price: we own about one update a year. Second choice: `uax29/v2`, less work, but every program that uses graphemes gets a third-party module and its rules for invalid text.

**No use, no cost.** Not the Kotlin package but the Go package decides: only `rt/grapheme` holds the tables, no other package of `rt` imports it, and the calls name it directly. Go links only imported packages. A check in the gate holds this (E3).

**Result of E3 (P-520, 2026-12-25): ranges.** The tables are the 1371 runs of characters of one class, found by a binary search. Both forms give the same clusters.

| | ranges | trie (two stages, blocks of 64) |
|---|---|---|
| tables | 5,484 bytes | 16,832 bytes |
| binary of a hello program, `-s -w` (1,900,704 bytes without graphemes) | +8,192 bytes | +20,480 bytes |
| `graphemeCount()`, ASCII | 359 MB/s | 320 MB/s |
| German, Russian, Chinese | 101, 58, 89 MB/s | 176, 121, 179 MB/s |
| Korean, Hindi, emoji | 61, 102, 125 MB/s | 112, 199, 311 MB/s |

(Go 1.27.5, Ryzen 7 3700X under load, `go test -bench`; on the same texts `uniseg` v0.4.7 33 to 95 MB/s and `uax29` v2.7.0 117 to 278 MB/s.) A trie is twice as fast outside ASCII. The
uses are a cursor, a shortened title and a count for a user, short texts; so the smaller form wins, whose generated file can also be read at an update.

**Fixed with P-520:** the version is that of the newest supported Go release, 17.0 for Go 1.27 (Go 1.26 has 15.0), not 18.0: `isLetter()` and `graphemes()` know the same characters, and
rule GB9c changes with 18.0. `graphemeBoundaryBefore(0)` is 0 and `graphemeBoundaryAfter(length)` is `length`, a cursor at the end stays; an index inside a grapheme gives its start or its
end, one outside `0..length` throws `IndexOutOfBoundsException`. The functions that read from the end start at a safe point, not at the front. [How to update the tables](../unicode-update.md).

**Display width** (terminal cells) is **out**. It depends on the terminal and the font, needs further tables, and is a heuristic (`uniseg` calls its own "similar to wcwidth"). Way out: `import go.github.com.rivo.uniseg.*` and `stringWidth`.

### 5. Normalisation and case

| Topic | Decision | Way out |
|---|---|---|
| NFC / NFD | out. `"é"` in its two forms is unequal, as on the JVM. In Swift it is equal | `golang.org/x/text/unicode/norm` by import (`NFC.string(s)`; stub not tried) |
| `equals(ignoreCase)`, `compareTo(ignoreCase)` | in (P-500), one code point against one: `"ß"` and `"SS"` are unequal, as on the JVM | `cases.Fold` of `golang.org/x/text`, also for the rules of a language (no `Locale` here) |

`String.uppercase()` is Go's `strings.ToUpper`, one code point to one: `"ß"` stays `"ß"`, but `'ß'.uppercase()` is `"SS"` (Q1046) and Kotlin's `"ß".uppercase()` is `"SS"`. The final sigma of `lowercase()` differs from the JVM as well (not checked by a run).

> **Decided, Q7: `String.uppercase()` stays Go's; `"ß"` stays `"ß"`.** Reason: keep `strings.ToUpper` and document it (ADR-0059 item 1: the mapped Go function has a rule). Price: `String` and `Char` disagree for `ß` and ligatures. The alternative is a small table in `strutil`; every `strings.ToUpper(s)` in the generated Go becomes `strutil.ToUpper(s)`.

### 6. Invalid UTF-8

A `String` may hold any bytes: from Go calls, `unsafeString()`, or a `substring` that cuts. `decodeToString()` already repairs its input as the JVM does (P-403).

| View | A broken byte is | Round trip |
|---|---|---|
| `String`, `substring`, `take`, `drop`, `chunked` | itself, untouched; `take` counts it as one character | exact |
| `for (c in s)`, `s[i]`, `count()`, `toCodePoints()` | U+FFFD, one per byte (Go's `range`) | **lossy**: 1 byte becomes 3 |
| `graphemes()` | a grapheme of its own with the original byte; nothing joins to it | exact |
| `utf16Length()` | one unit, as `compareToUtf16` reads it | - |
| `uppercase()`, `map`, `filter`, `reversed` | U+FFFD in the result (`strings.ToUpper` replaces it when the text is not all ASCII) | lossy |

There is no exception. New code takes widths from `range` or `DecodeRuneInString`, never from the width of the decoded `Char`: that is the present bug in `trimStart { }`, `trimEnd { }` and `replaceFirstChar { }`.

### 7. UTF-16 only by name (`gokotlin.text`)

| Function | Meaning |
|---|---|
| `s.compareToUtf16(t)`, `utf16Comparator` | as today |
| `s.utf16Length()` | what `length` is on the JVM and in JavaScript |
| `s.utf16OffsetOf(index)` | byte index to UTF-16 offset |
| `s.indexOfUtf16Offset(offset)` | UTF-16 offset to byte index |

An offset inside a character gives the start of that character; one outside the text throws `IndexOutOfBoundsException`. UTF-16 is the default position unit of LSP and every server must support it; UTF-8 can be negotiated ([LSP](https://microsoft.github.io/language-server-protocol/specifications/lsp/3.17/specification/)). No UTF-16 array type: `import go.unicode.utf16.*` has one.

### 8. What follows for `Regex` and `format`

Only the unit, the rest is in their own ADRs (A4, A5): `MatchResult.range` and group ranges are **byte ranges**, so `s.substring(m.range)` is right. Width and `%.5s` precision in `format` count **code points**, as `padStart` and Go's `fmt` do.

### 9. Cost

| Operation | Today | After | ASCII fast path |
|---|---|---|---|
| `take(n)`, `drop(n)` | O(1) | O(n), walks `n` characters; no allocation | `range` handles ASCII bytes without a decoder call; if `n >= len(s)` no walk |
| `takeLast(n)`, `dropLast(n)` | O(1) | O(n), from the end | the last bytes are checked first |
| `count()`, `padStart`, `toCodePoints()` (4 bytes per character) | O(length) | same | the first two in Go's `RuneCountInString` |
| `last()` | O(length) | O(1) with `DecodeLastRuneInString` | - |
| `random()`, `utf16Length()`, offset conversions | - | O(length) | possible: all ASCII means index = offset |
| `graphemes()`, `takeGraphemes(n)` | - | O(bytes visited) | two ASCII bytes in a row are a border, except CR LF |
| `takeLastGraphemes`, `graphemeBoundaryBefore` | - | O(bytes visited) from the end or the index, back to a safe point (P-520) | - |

**Trap:** `while (s.isNotEmpty()) s = s.drop(1)` stays linear (each call walks one character). `for (i in ...) s.drop(i)` becomes quadratic.

Experiments, after the current batch:

| | What | Decides |
|---|---|---|
| E1 | `take(n)` as slice, as `range` walk, with a check of the first `n` bytes; ASCII, mixed; n = 1, 10, 1000 | form of `strutil.Take` |
| E2 | count `String.take` / `drop` in the sample projects by kind of argument, on the IR | value of the warning |
| E3 | size of a hello program without and with one call of `graphemes()`; tables as ranges or as a trie, size and speed | "no use, no cost"; form of the tables |
| E4 | alias probe: `typealias CodePoint = Char` beside `fun CodePoint(code: Int)`, `@OptIn` in user code, the IDE probe | Q3 is possible at all |
| E5 | fuzz: `take(n) + drop(n) == s`, `takeLast` against `drop`, `graphemes().joinToString("") == s`, also for broken bytes | section 6 |
| E6 | JVM run of the table in Context, `ignoreCase` pairs, final sigma | expected golden outputs |

### Generated Go (sketch, not run)

```go
// 1  val title = s.take(20)
title := strutil.Take(s, 20)
// 2  val i = s.indexOf(':');  val key = s.substring(0, i)      unchanged, bytes
i := strings.IndexRune(s, ':')
key := s[0:i]
// 3  s.forEachIndexed { i, c -> if (c == '\t') println(i) }
for i, c := range s {
	if c == '\t' {
		fmt.Println(i)
	}
}
// 4  val cps = s.toCodePoints();  val mid = cps[cps.size / 2]
cps := []rune(s)
mid := cps[len(cps)/2]
// 5  for (g in s.graphemes()) println(g);  val col = line.utf16OffsetOf(i)
for g := range grapheme.All(s) {
	fmt.Println(g)
}
col := strutil.UTF16Offset(line, i)
```

`strutil.Take` returns `s` when `n >= len(s)` (never more characters than bytes), else it walks `for i := range s` and returns `s[:i]` after `n` steps.

## Consequences

- `s.first() + s.drop(1)`, `s.dropLast(1)` and `s.chunked(2)` are right for every code point. They still split a flag or `e` + accent; only the grapheme functions do not.
- Two units stay in one API. The rule "index = bytes, number = characters" has to be learned; `s.take(s.length)` is still the whole text.
- **Docs:**

| Place | Change |
|---|---|
| `guide/strings.mdx`, "UTF-8: bytes versus characters" | the lists of byte and character functions become the rule and the table of section 1; examples with `"été"`, a flag, `toCodePoints` |
| same page, "Available API", "Differs from JVM Kotlin" | `take` ... "(bytes)" is wrong: a table with a "counts" column; `count()` exists; `codePointAt`, `codePoints()`; new sections "Graphemes", "UTF-16" |
| `decisions/strings.mdx` | the rule, why not two string types; `s.runeCount`, `s.runes`, `s.bytes` lack parentheses (wrong today) |
| `docs/dialect.md` | D7 row, `:581`, `:624`, `:625`, `:628`, `:637`; `:672` links to an ADR file that does not exist (`0020-string-indices-are-bytes.md`) |
| `CHANGELOG.md` `:576`, plan D7, ADR-0020 | Q371 out of the won't-fix list; "amended by 0061" |

- **Tickets**, in this order (P-numbers to be given):

| | Content | Size | Needs |
|---|---|---|---|
| 1 | Width of a broken byte in `trimStart { }`, `trimEnd { }`, `replaceFirstChar { }` | S | - |
| 2 | `take` family in code points, `count()`, the warning, changelog, docs | S to M | E1, E2 |
| 3 | P-500, character functions | M | Q1, 2 |
| 4 | P-501, `setCharAt` and `deleteCharAt` | S | Q2 |
| 5 | `toCodePoints()`, `concatToString()`, old names | S | Q4, Q5 |
| 6 | `kotlin.text.unicode` names | S to M | Q3, E4 |
| 7 | UTF-16 offsets | S | - |
| 8 | `rt/grapheme`: generator, tables, tests, `gokotlin.text` functions | M to L | Q6, E3 |

## Alternatives rejected

- **Two string types of equal rank:** a conversion at every library call, Go binding, template and map key (`strings-model.md`).
- **UTF-16 indexes as on the JVM:** no Go API uses them; every operation converts (D7).
- **Code point indexes for `String`:** `s[i]` becomes O(n) (ADR-0020). As a view it is section 3.
- **Graphemes as the unit of `String`, as in Swift:** every program carries the tables, results change with the Unicode version, `Char` could not be a `rune`.
- **Keep `take` in bytes, `chunked` in characters:** two families that disagree (`adr-strings.md`, A2 b).

## Sources

Read on 2026-12-25. From local module sources: versions, table sizes and test counts of `uniseg` and `uax29`, Go 1.27.5 (`strings`, `utf8`, the spec text on `range`). From memory, not verified: the JVM results named in section 5.
