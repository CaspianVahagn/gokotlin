# Strings: why the gaps exist, what the ADRs say (P-500, P-501, P-504, P-495 `lastIndexOf`)
Research of 2026-12-25. Read from sources only; nothing was compiled or run. Go facts are from the installed Go 1.27.5 sources, Java and Kotlin facts from the JDK 25.0.5 and kotlin-stdlib 2.4.21 sources. "Expected" results still have to be confirmed by a run (section 6).

## 1. Summary
- No ADR forbids any function of the four tickets. `Regex` and `format` were a scope limit of the POC, the character functions were never got to.
- Can go ahead: `lastIndexOf("")`, most of P-500 (by-index functions, functions that visit characters without an index), `Char` and the append side of P-501.
- **Owner decisions:** (A1) which index `mapIndexed` and friends give, (A2) whether `take` / `drop` / `chunked` count bytes or characters, (A3) what `sb[i] = c` and `deleteCharAt(i)` do to a multi-byte character, (A4) an ADR for `Regex`, (A5) an ADR for `format`.
- Main collision today: `s.first() + s.drop(1)` and `s.dropLast(1)` mix characters and bytes and give broken UTF-8 for `"été"`.
- `Regex`: some Java patterns are accepted by Go with another meaning (`[a-z&&[^b]]`, `\v`, `(?U)`). They must be rejected, not passed on.
- `format`: `%.2f` of `1.005` is `1.01` in Java and `1.00` in Go; needs a small rt helper. No reflection is needed.
- Should stay out: lookaround, back references, a non-constant `format` string, `Locale`, `CharSequence` as a type of user code.

## 2. Why it is missing today
| Gap | Recorded reason | Source | Kind; still true? |
|---|---|---|---|
| `Regex`, `toRegex` | "regex out of POC", later "already listed as not provided" | S2-07 Scope; P-62 Scope; `docs/dialect.md:649` | scope limit, no technical reason recorded. Not in the won't-fix list of `CHANGELOG.md`. No longer true |
| `String.format` | "out of POC" | S1-05, S2-07, P-62 Scope | as above |
| `ignoreCase` | `startsWith`: "No `ignoreCase`" without a reason; "not in the stdlib, new API" | `Strings.kt` (P-257), P-382 table | never got to it. `replace(Char, Char, ignoreCase)` exists (P-415) |
| `split(limit)` | "`split` no `limit`", a statement only | P-484 completion note | never got to it |
| `count()` | "not provided", use `runeCount()` | Q371, `docs/dialect.md` String table | left out on purpose, no reason given; probably D7, since Kotlin's `count()` is `length` |
| `map`, `filter`, `getOrNull`, `firstOrNull`, `chunked`, `zip`, ... | no recorded reason | S2-07 lists a fixed set; P-24, P-62, P-114, P-415, P-437 added what a program needed | never got to it |
| `take(n)` cuts a character | accepted: "drop (documented behaviour)" | Q371 (`docs/close_questions.md:263`), won't-fix list `CHANGELOG.md:575`; repeated in P-161, P-484 | decided on purpose, see A2 |
| `split("")` | owner 2026-12-08: Go semantics | Q472, `CHANGELOG.md:573` | decided, unchanged |
| `StringBuilder.insert`, `appendLine(Int)` | "not ticketed here" | Q1102 | never got to it |
| `delete`, `reverse`, `sb[i] = c` | no recorded reason. The builder is a Go `*strings.Builder`, which only appends | S2-07 Scope and completion note, `TypeMapper.kt:1302` | consequence of the Go type; `setLength` (P-257) shows the way out |
| `CharSequence` in user code, `StringBuilder` as one | Q1051 open: only inline stdlib bodies see it; the stub interface has no members | `stdlib/src/kotlin/String.kt:7` | not built; not needed for these tickets |
| `toByteArray(charset)` | a Go string is UTF-8; `Charsets.UTF_8` would be "a small stdlib addition" | Q496 | open; the UTF-8 form is possible |
| `"abc".lastIndexOf("")` | none, a bug | `strings.LastIndex` in `Strings.kt` | see 4.1 |

## 3. What the ADRs demand
| Rule | Source |
|---|---|
| `length` is `len(s)` | D7, `gokotlin-implementation-plan.md:72` |
| "`length`, `substring`, `indexOf` and every index stay in bytes"; `s[i]` is the character that starts at byte `i`, U+FFFD inside a character | ADR-0020 Decision |
| "Code that counts characters uses `for (c in s)` or `runes()`" | ADR-0020 Consequences |
| `for (c in s)` walks code points | Q68 |
| `padStart` / `padEnd` count code points | Q81, P-12 |
| Go has a rule or the mapped library function has one: Go wins, documented. Else Kotlin's contract with its exceptions | ADR-0059 items 1 and 2 |
| "Generated Go never uses reflection for gokotlin's own features" | `docs/dialect.md:2750` (owner 2026-12-14); no ADR of its own |
| No API that is new in Go 1.27 | ADR-0034 Consequences |

**What ADR-0020 leaves open:** it speaks of indexes. It does not speak of a *count of characters* as an argument (`take(n)`, `chunked(n)`), of the index handed to a lambda, or of `count()`.

### 3.1 Bytes or characters, function by function
"0020" = answered by ADR-0020 / D7. "Q" = recorded in a question. "open" = not recorded, the proposal is mine.

| Functions | Unit | Basis |
|---|---|---|
| `length`, `lastIndex` (`length - 1`), `indices` | bytes | 0020 |
| `s[i]`, `elementAt(i)`, `getOrNull(i)`, `getOrElse(i)`, `elementAtOrNull`, `elementAtOrElse` | byte index, result a character; U+FFFD inside a character, `null` / default outside `0 until length` | 0020 (`elementAt(i)` is `this[i]` in Kotlin) |
| `substring`, `subSequence`, `slice(range)`, `removeRange`, `replaceRange` | byte range | 0020 |
| `slice(listOf(0, 2))` | byte indexes, characters as result | 0020 |
| `indexOf`, `lastIndexOf`, `indexOfAny`, `indexOfFirst`, `indexOfLast` | byte index (the predicate sees characters) | 0020; so `s.substring(i)` and `s[i]` work with the result |
| `regionMatches(offset, other, otherOffset, length)` | bytes | 0020 for the offsets; `length` open |
| `startsWith(p, i)` | byte index | 0020, P-257 |
| `first`, `last`, `single`, `firstOrNull`, `find`, `findLast` | characters | S2-07; `"é".single()` is `'é'` |
| `map`, `flatMap`, `filter`, `partition`, `forEach`, `onEach`, `fold`, `scan`, `reduce`, `sumOf`, `max`, `groupBy`, `associate*`, `toSet`, `toList`, `asSequence`, `asIterable` | characters | follows `for (c in s)`, Q68 |
| `takeWhile`, `dropWhile`, `takeLastWhile`, `dropLastWhile` | characters, cut always at a border | as `trimStart { }`, P-437 |
| `zip`, `zipWithNext` | pairs of characters | open; the byte view makes no sense |
| `reversed` | characters | S2-07 |
| `commonPrefixWith`, `commonSuffixWith` | characters, cut at a border | open; Kotlin itself steps back so as not to split a surrogate pair |
| `count()` | characters (= `count { true }`, `toList().size`) | open. Kotlin has `count() == length`; that identity breaks |
| `padStart`, `padEnd` | characters | Q81 |
| `take`, `drop`, `takeLast`, `dropLast` | **bytes** | Q371, see A2 |
| `chunked(n)`, `windowed(n, step)` | open, see A2 | P-500 says characters |
| index of `mapIndexed`, `forEachIndexed`, `filterIndexed`, `foldIndexed`, `withIndex` | open, see A1 | "every index" of ADR-0020 points to bytes |
| `toCharArray()[i]`, `toList()[i]`, `runes()[i]` | character position | they are lists |

### 3.2 Combinations that are wrong for non-ASCII text
| Kotlin people write | Result for `"été"` (5 bytes, 3 characters) | Answered? |
|---|---|---|
| `s.mapIndexed { i, c -> s[i] }` | right with the byte index, wrong with the character position | A1 |
| `s.filterIndexed { i, _ -> i % 2 == 0 }`, `other[i]` of a parallel list | wrong with the byte index, right with the position | A1 |
| `for (i in s.indices) s.getOrNull(i)` | five values, two of them U+FFFD | 0020 |
| `s[s.lastIndex]`, `s[s.length - 1]` | U+FFFD; `s.last()` is right | 0020 |
| `s[i] == s[s.length - 1 - i]` (palindrome) | `false`; `s == s.reversed()` is right | 0020 |
| `s.substring(i, i + 1)` | half a character | 0020 |
| `s.first().uppercase() + s.drop(1)`, `s.take(1).uppercase() + s.drop(1)` | broken UTF-8; `replaceFirstChar { }` is right | A2 |
| `s.dropLast(1)` to remove the last character | cuts `é` in half | A2 |
| `s.chunked(2).first() == s.take(2)` | differs if one counts characters and the other bytes | A2 |
| `s.takeWhile { it != 't' } + s.drop(1)` | mixes units | A2 |
| `" ".repeat(20 - s.length) + s` | 15 blanks, not 17; `padStart(20)` is right | 0020 |
| `for (i in 0 until s.count()) s[i]`, `s.count() == s.length` | stops early; not equal | open, document |
| `s.lowercase().indexOf(x)` used in `s.substring(...)` | wrong offset where a case pair has another byte width (`'K'` U+212A is 3 bytes, `'k'` 1) | document |

## 4. Fits today's ADRs
### 4.1 P-495, `lastIndexOf("")`
- Kotlin: the default start index is `lastIndex`, so `"abc"` gives 2 and `""` gives -1. Fix: `strutil.LastIndex(s, sub)` returning `len(s) - 1` for an empty `sub`; a constant non-empty `sub` stays `strings.LastIndex(s, "x")`.
- For `"é"` it is 1, inside the character. That is D7's `lastIndex`; say so in `docs/dialect.md`.
- `substringBeforeLast("")` and `substringAfterLast("")` are built on it and are wrong too: from the sources `"abc".substringBeforeLast("")` is `"abc"`, Kotlin `"ab"`; `substringAfterLast("")` is `""`, Kotlin `"c"`. Add them to the ticket.
- `strutil.LastIndexFrom` (with a start index) already gives Kotlin's result for `""`. Only the `String` overload with a start index is missing.

### 4.2 P-500, no decision needed
| Kotlin | Go (sketch) |
|---|---|
| `s.map { it.code }` | `for _, c := range s { out = append(out, int(c)) }` |
| `s.filter { p }` | loop with `sb.WriteRune(c)` |
| `s.indexOfFirst { p }` | `for i, c := range s { if p { idx = i; break } }`: Go's `range` already gives the byte index |
| `s.takeWhile { p }` | the same loop, then `s[:i]` |
| `s.getOrNull(i)` | `strutil.CharAtOrNil(s, i)` or an inline bounds check |
| `s.substring(1..3)`, `removeRange` | `s[1:4]`, `s[:a] + s[b:]` |
| `s.split(",", limit = 2)` | `strings.SplitN(s, ",", 2)` |
| `a.equals(b, ignoreCase = true)` | `strings.EqualFold(a, b)` |
| `s.toBoolean()` | `strings.EqualFold(s, "true")` |
| `s.isNullOrEmpty()` | `s == nil \|\| *s == ""` |

Traps:
- **`limit = 0` means "no limit" in Kotlin, but `strings.SplitN(s, d, 0)` returns `nil`.** A negative limit is an `IllegalArgumentException` in Kotlin, "all" in Go.
- **`ignoreCase` searches cannot lower both texts first** (offsets move, see 3.2) and cannot slice `len(prefix)` bytes. They need helpers that walk characters: `strutil.IndexFold`, `HasPrefixFold`, `HasSuffixFold`.
- `EqualFold` uses simple case folding. It should differ from Kotlin only for the Turkish `'ı'` and `'İ'`, which Kotlin treats as equal to `'i'`. ADR-0059 item 1 allows it, documented. `replace(Char, Char, ignoreCase)` of today follows Kotlin's rule; use one rule for both.
- `subSequence` returns `CharSequence` in Kotlin. Declare `String` (a subtype) so that Q1051 stays out.
- **Existing weakness:** `trimStart { }`, `trimEnd { }` and `replaceFirstChar { }` compute the width of a character as `c.toString().length`. A broken byte is read as U+FFFD, so the width is 3 and not 1: `replaceFirstChar` on `"é".drop(1)` slices past the end. New code must take offsets from `range`. Needs a small ticket.

### 4.3 P-501, no decision needed
| Kotlin | Go (sketch) |
|---|---|
| `sb[i]`, `sb.indexOf(x)`, `sb.substring(a)`, `sb.contains(x)` | on `sb.String()`, which does not copy |
| `sb.lastIndex` | `sb.Len() - 1` |
| `sb.append(s, 1, 3)` | `sb.WriteString(s[1:3])` |
| `StringBuilder(16)` | a new builder with `Grow(16)` |
| `appendLine(42)` | `sb.WriteString(strconv.Itoa(42) + "\n")` |
| `sb.reverse()` | `strutil.Reverse(sb)`, characters |
| `sb.insert(i, x)`, `delete(a, b)`, `replace(a, b, x)` | `strutil.Insert(sb, i, x)` ..., byte indexes as in `setLength` |
| `c + "b"` | `string(c) + "b"` |
| `Char(97)`, `'a'.isISOControl()`, `7.digitToChar()` | `rune(97)`, `unicode.IsControl('a')`, small helper |

`digitToInt()` takes only ASCII digits, as `toIntOrNull` does (audit README, "small, not ticketed"); document.

**The Go type of a builder that is changed in the middle.** Today it is `*strings.Builder` (S2-07). `String()` shares the buffer without a copy, which is safe only because written bytes never change.

| Option | Append-only use | Change in the middle | Judgement |
|---|---|---|---|
| 1. Keep the type; helpers take `String()`, `Reset()`, write the new text (as `strutil.SetLength`, P-257) | unchanged | O(n) copy and an allocation per call. The JVM also moves O(n), without the allocation | **recommended**: precedent exists, Go stays idiomatic |
| 2. P-501: a `[]byte` type "only where such a function is called" | unchanged | cheap | one Kotlin type with two Go types. A builder that is a parameter, a field, or crosses a library header (ADR-0045) cannot be decided at the call. Only for locals that do not escape |
| 3. Always an own `*rt.StringBuilder` over `[]byte` | same appends plus a flag "text handed out"; own name in place of `strings.Builder` in every program | in place, one copy after a `toString()` | possible later; needs an amendment of S2-07's mapping |
| 4. Write into the buffer of `strings.Builder` with `unsafe` | - | cheap | no: changes texts that were already returned |

`sb.deleteCharAt(sb.length - 1)` in a loop is the one common use where option 1 is noticeably slower (experiment E4).

## 5. ADR amendments to discuss
### A1 · ADR-0020: the index given to a lambda
- **Present:** "`length`, `substring`, `indexOf` and every index stay in bytes". Read by the letter it covers `mapIndexed`; when it was written no such function existed for `String`.
- **Proposed wording:** "The index that `mapIndexed`, `forEachIndexed`, `filterIndexed`, `foldIndexed`, `withIndex` and `indexOfFirst` give for a `String` is the byte index at which the character starts, so `s[i] == c` holds. The position of a character is `s.toList().withIndex()`. `count()` is the number of characters."
- **Alternative, character position:** right for `i % 2` and parallel lists, wrong for `s[i]` and `s.substring(0, i)`. Needs a counter beside the loop.
- **Costs:** byte index is Go's `for i, c := range s`, no extra variable. Both are the same for ASCII.
- **Recommendation:** byte index.
- **Question: is the `i` of `s.mapIndexed { i, c -> }` the byte index (`s[i] == c`), or the position of the character?**

### A2 · Q371 / ADR-0020: functions that take a number of characters
- **Present:** `take`, `drop`, `takeLast`, `dropLast` count bytes "like `substring`, D7" and may cut a character. Confirmed three times (P-62, P-161, P-484). `padStart` counts characters.

| Option | Example `"été"` | What it breaks or costs |
|---|---|---|
| (a) Keep; `chunked` / `windowed` in bytes too | `take(1)` is broken UTF-8 | nothing changes. O(1) slices. `chunked(2)` gives broken pieces |
| (b) Keep; `chunked` / `windowed` in characters | `chunked(1)[0]` is `"é"`, `take(1)` is not | the two families disagree |
| (c) Bytes, but cut at a border | rounding down: `take(1)` is `""`, and `while (s.isNotEmpty()) s = s.drop(1)` can loop for ever. Rounding up: `take(n)` may be longer than `n` | valid UTF-8, still another count than Kotlin |
| (d) Warning on `take(constant)` | unchanged | the compiler cannot know whether a text is ASCII, so nearly every use is warned |
| (e) Characters for all of them | `take(1)` is `"é"` | reverses Q371. `s.take(s.indexOf(x))`, `s.drop(prefix.length)`, `s.take(s.length - 1)` become wrong for non-ASCII text (`substring` is right there). O(n) walk instead of a slice |

- **Proposed wording for (e):** "An *index* counts bytes, a *number of characters* counts code points: `take`, `drop`, `takeLast`, `dropLast`, `chunked`, `windowed`, `padStart`, `padEnd`. For a byte limit use `substring(0, n)`."
- **Recommendation:** (e). It equals JVM Kotlin for all text up to U+FFFF, removes the mix with `first()` and `takeWhile`, and keeps UTF-8 valid. It is a breaking change of behaviour, and Q371 leaves the won't-fix list. If the owner keeps Q371, then (b) with the difference written into the table.
- **Not checked:** how often `take(index)` occurs in real gokotlin programs. The uses I read in `launcher/` have list receivers.
- **Question: do `take(n)` and `drop(n)` keep counting bytes, or does everything that takes a *number of characters* count characters, like `padStart`?**

### A3 · ADR-0020: writing one character of a `StringBuilder`
- **Present:** only reading is defined.
- **Proposed wording:** "`sb[i] = c`, `setCharAt(i, c)` and `deleteCharAt(i)` replace or remove the whole character that starts at byte `i`; the length may change. An `i` inside a character throws `IllegalArgumentException`."
- **Alternatives:** act on one byte (broken UTF-8); or take the character that contains byte `i`, which makes `deleteCharAt(length - 1)` right for every text.
- **Recommendation:** the containing character for `deleteCharAt`, because `deleteCharAt(length - 1)` is the common use; the exception for `setCharAt`.
- **Question: may `deleteCharAt(i)` with an `i` inside a character remove that character, or must it throw?**

### A4 · New ADR: `Regex` on Go's `regexp`
No ADR speaks against it. `import go.regexp.*` works today and the launcher uses it (`mustCompile`, `quoteMeta`, 8 files); it stays the way to Go's own API.

**Differences**

| Construct | Go | Consequence |
|---|---|---|
| lookahead, lookbehind, `\1`, `a++`, `(?>x)`, `(?x)`, `\G`, `\R`, `\X`, `\h`, `\Z`, `\uXXXX` | compile error | loud |
| `\p{Alpha}`, `\p{IsLatin}`, `\p{javaLowerCase}`, `\p{InGreek}` | error; `\p{Lu}`, `\p{Greek}` work | loud |
| `x{1001}` | error (limit 1000) | loud |
| `[a-z&&[^b]]`, `[a[bc]]` | read as ordinary characters | **silently different** |
| `\v` | one character (VT); Java a class of line breaks | **silently different** |
| `(?U)` | swaps greedy and lazy; Java Unicode classes | **silently different** |
| `\s` | without U+000B | silent, small |
| `.` and `$` | `.` stops only at `\n`; `$` only at the very end. Java also knows `\r`, U+0085, U+2028, U+2029, and `$` matches before a last line break | silent |
| `(?i)` inside a pattern | Unicode; Java ASCII only. `RegexOption.IGNORE_CASE` is Unicode in both | silent, small |
| alternation | leftmost-first, as Java | same |
| empty matches | an empty match directly after a match is skipped: `"baac"` with `a*` replaced by `X` should be `XbXcX`, Java `XbXXcX` | silent, rare |
| `$1x`, `\$` in a replacement | `$1x` is the group named `1x` (empty text), `$$` is the escape | must be translated: `${1}x`, `$$` |
| `MatchResult.range` | bytes | right with `s.substring(range)`, ADR-0020 |
| `find(input, startIndex)`, `matchAt` | no public API. Slicing the text changes what `^` and `\b` see | leave out |
| `matches()` | Go only searches | second pattern `\A(?:p)\z` |
| `Regex.split` | Go's `Split` drops an empty first piece of an empty match | own loop over the match indexes |

**Cost.** Go's matcher is linear in the text, so no pattern can hang; for ordinary patterns speed against the JVM is not measured. **Binary size:** `rt/throwable.go:912` already has a package variable `regexp.MustCompile(...)`, so a program that imports `rt` should link `regexp` today, and `Regex` adds little (E2).

**Form.** Package `rt/regex` with a type `*regex.Regex` around `*regexp.Regexp`; `MatchResult` holds the text and the index list. A constant pattern is a package variable, compiled once. That moves the work to program start, also for a pattern that is never used; a lazy variable avoids it (E3).

**Decision needed: patterns that Go reads differently.** (R1) pass everything on and document (ADR-0059 item 1). (R2) as R1, but reject the constructs marked silently different: a diagnostic for a constant, an exception for a run-time pattern. (R3) translate Java's syntax; much code, twice (compiler and rt). **Recommendation: R2.** It needs one scanner of the *pattern* in the compiler and one in `rt`; the rest of a constant's syntax can be checked by `regexp/syntax` in `gokt-bind`, which every build already runs (ADR-0058).

**Proposed wording:** "`Regex` is Go's `regexp`. Its syntax is RE2; what RE2 lacks or reads differently is reported. Ranges are byte ranges. Empty matches follow Go."

**Question: is `Regex` with RE2 syntax, without lookaround and back references and with an error for the patterns Go reads differently, good enough to carry Kotlin's name?**

### A5 · New ADR: `format`
| Java | Go's `fmt` | Handling |
|---|---|---|
| `%.2f`: rounds the digits of `Double.toString` half up; `1.005` is `1.01`, `0.5` with `%.0f` is `1` | rounds the exact binary value; `1.00`, `0` | `rt.FormatFixed(x, 2)` on the shortest digits (`strconv`), as `rt.FormatDouble` does. ADR-0059: Kotlin's contract |
| `%e` | same shape (`e+01`), same rounding question | helper |
| `%g` | other rule (Java 6 digits, zeros kept) | diagnostic |
| `%,d`, `%(d` | none | helper with `,`; diagnostic for `(` |
| `%b` | **binary number** | `%t` / `strconv.FormatBool` |
| `%n`, `%%` | none, `%%` | `"\n"`, `%` |
| `%x` of a negative `Int` | `-1` | convert to `uint`; 16 digits, `Int` has 64 bits here |
| `%s` of any value, `null` | `%!s(int=3)` for a number | text of the string template first |
| `%2$s` | `%[2]s` | resolved by the compiler |
| `%S`, `%h`, `%a`, `%t...` | none or different | diagnostic (`%S` can be done) |
| decimal comma of the default `Locale` | always a point | documented; no `Locale` parameter |
| width | code points; Java UTF-16 units | documented, as `padStart` |
| wrong type or missing argument (exception) | text in the output | diagnostic |

**Go produced.** (F1) concatenation, as a string template: `strconv.Itoa(n) + "-" + name`. (F2) `fmt.Sprintf("%05d|%-5s", n, name)`.
**Is `fmt.Sprintf` allowed?** The rule forbids reflection for gokotlin's own features. `fmt` handles `int`, `string`, `float64`, `bool` by a type switch ("Some types can be done without reflection", `fmt/print.go`), generated Go already contains `fmt.Println` and `fmt.Sprint` (`Templates.kt:62`), and `rt` imports `fmt`. It is acceptable when only basic types are passed; the compiler converts everything else to text first. Each argument is boxed. `go vet` checks the format as well.
**Recommendation:** F1 when there are only plain `%s`, `%d`, `%c`, `%n`, `%%`; F2 with basic types when there are widths or flags; `%f` always through `rt.FormatFixed`.

**A format that is not constant:** (1) diagnostic that names `go.fmt.sprintf` (Go's syntax) as the way out; (2) an interpreter of Java's format in `rt` with `any` arguments. Handing it to `fmt.Sprintf` unchanged would be silently wrong (`%b`, `%n`, `%.2f`). **Recommendation:** (1), and (2) only when a program needs it.

**Proposed wording:** "`format` takes a constant format in Java's syntax, translated at compile time. Numbers are written as on the JVM with `Locale.ROOT`. Other formats are a diagnostic."

**Question: is `format` with a constant format string only, and always with a decimal point, enough?**

## 6. Experiments for later
| | What | Meaning of the result | Effort |
|---|---|---|---|
| E1 | JVM run of non-ASCII probes for table 3.2, the `ignoreCase` pairs, `%.2f` / `%.0f`, empty regex matches, `substringBeforeLast("")` | confirms the expected values; they become golden outputs | small |
| E2 | size of a hello program with `rt`, with and without the `regexp` of `rt/throwable.go`, and with `Regex` | if `regexp` is already paid, size is no argument. If it is large, `closureSuffix` could be hand written | small |
| E3 | start time with 0, 10, 100 package-level patterns, eager against lazy | decides eager or lazy variables | small |
| E4 | `deleteCharAt(length - 1)`, `insert(0, c)`, `setCharAt` on 100 B, 10 kB, 1 MB: options 1 and 3; append-only for option 3 against `strings.Builder` | option 3 only if option 1 is badly slower on real sizes and appends stay equal | medium |
| E5 | `take(n)` as slice against a character walk, ASCII and mixed text, n = 10, 1000 | the price of A2 (e) | small |
| E6 | count `String.take` / `drop` calls by argument (constant, `length`, `indexOf`) in the sample projects, on the IR | how much A2 (e) would change | small |
| E7 | `Regex` against the JVM on five usual patterns | numbers for the ADR and the docs | small |

## 7. Docs pages
**`guide/strings.mdx`**

| Section | Change |
|---|---|
| Parsing text | add `split(limit)`, `lineSequence`, `toBoolean` |
| UTF-8: bytes versus characters | first paragraph lists `take`, `drop`, `takeLast`, `dropLast` as bytes: wrong with A2 (e). Replace the lists by "an index counts bytes, a number of characters counts characters" and a short form of table 3.1. Example: `"été"` with `mapIndexed`, `indexOfFirst`, `take`, `chunked` |
| same, bullets | add `s[s.lastIndex]` against `s.last()`, and `count()` against `length` |
| Bytes | "A `Charset` argument is not supported (Q496)" if the UTF-8 form is added |
| new: Upper and lower case | `ignoreCase`, the Turkish `ı` |
| new: Regular expressions | `find`, `findAll`, `replace { }`, `groupValues`, byte ranges, table of RE2 differences, `import go.regexp.*` |
| new: Formatting | constant format, supported conversions, rounding, no `Locale` |
| Available API | one long sentence, `take` and `drop` twice; make it a table with a "counts" column |
| Differs from JVM Kotlin | the bullet "Not provided: regular expressions ..., `split` with a `limit`, `ignoreCase`, `count()`" goes away |

**Others**
- `guide/builders.mdx`, "StringBuilder": add `insert`, `delete`, `reverse`, `sb[i]`; say that they copy the text.
- `decisions/strings.mdx`: the rule (A1, A2), "What it costs you"; a "Why RE2" paragraph. Fix now: "`s.runeCount`, `s.runes`, `s.bytes`" lack their parentheses.
- `decisions/reflection.md`: one sentence on why `fmt.Sprintf` with basic types is allowed.
- `reference/not-supported.md:34` and `:58`: remove what exists; add lookaround, back references, non-constant format.
- `reference/agents.mdx:53`, `:274`, `:326`.
- `docs/dialect.md`: String API table (`:581` ff., rows `take`, `takeLast`, `any`), `:649`. The last one is already wrong today: it says `split(vararg)` is not provided, P-114 added it.
- `CHANGELOG.md:575` (Q371) with A2 (e).

## 8. Corrections to the tickets
- **P-495:** add `substringBeforeLast("")`, `substringAfterLast("")` and `lastIndexOf(String, startIndex)`.
- **P-500:** split. (a) Texts: `ignoreCase`, `limit`, ranges, `toBoolean`, `isNullOrEmpty`, number parsing. It does not need P-497, because a `String` is no `Iterable`. (b) Characters: after A1 and A2; needs P-497 only for `IntRange` values (`"abc".indices` printed) and `withIndex()` as a value. The ticket says nothing about the index of `mapIndexed` or about `take`.
- **P-501:** replace "a `[]byte` type is used only where such a function is called" by option 1 (section 4.3). It needs A3 only for `setCharAt`, `deleteCharAt` and `sb[i] = c`.
- **P-504:** two tickets, `format` and `Regex`; they share nothing. "Reverses a documented limit" is true of `docs/dialect.md`, not of an ADR. Leave out `find(startIndex)` and `matchAt`. `findAll` returns a `Sequence`, which exists; it does not need P-505.
- **P-504:** the expected value of `"%.2f".format(1.005)` is `1.01`.
- **New small ticket:** character width of broken UTF-8 in `trimStart { }`, `trimEnd { }`, `replaceFirstChar { }` (4.2).
- **Order:** P-495, P-500 (a), P-501, `format`, P-500 (b), `Regex`.
