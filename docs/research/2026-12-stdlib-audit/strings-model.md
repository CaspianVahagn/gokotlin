# How should text work? (proposal for discussion, 2026-12-25)

Status: direction accepted by the owner on 2026-12-25; details and corrections (view type, "never cuts") in ADR-0061 (Proposed). The owner's idea: a "pure" string (Go, UTF-8) and a second type for characters, `string.toCodePoints()`.

## Four units, four purposes

| Unit | `"é"` as `e` + accent | flag 🇩🇪 | family emoji | Right for |
|---|---|---|---|---|
| byte (UTF-8) | 3 | 8 | 18 or more | files, network, parsers, `indexOf` + `substring` |
| UTF-16 unit | 2 | 4 | 8 or more | only for talking to the JVM, JavaScript, LSP |
| code point (our `Char`) | 2 | 2 | 5 or more | Unicode classes, `for (c in s)` |
| grapheme (what a reader calls a character) | 1 | 1 | 1 | cursor, backspace, cutting a title, counting for a user |

Code points repair umlauts and simple emojis. They do **not** repair flags, families, skin tones or combining accents: only graphemes do (Unicode UAX #29). Go's standard library has no graphemes.

## Proposal

1. **`String` stays Go's UTF-8 string**, one type for every API. Every index is a byte index (D7, ADR-0020).
2. **No function of `String` cuts a character in half.** What takes a *number of characters* (`take`, `drop`, `dropLast`, `chunked`) counts code points, as `padStart` does today. `substring` stays the byte tool.
3. **`s.toCodePoints()` gives a `CodePoints` value** (a Go `[]rune`): O(1) `size`, `[i]`, `slice`, `take`, `indexOf`, `reversed`, and `toString()` back. For algorithms that work with positions, where bytes are a trap. It never converts to `String` by itself.
4. **`s.graphemes()` gives a `Sequence<String>`**, with `graphemeCount()`, `takeGraphemes(n)`, `dropLastGraphemes(n)`. In a package of its own (`gokotlin.text`), so that only programs that use it carry the Unicode tables.
5. **UTF-16 only as named helpers** (`utf16Length`, next to the present `compareToUtf16`), never as an index of `String`.

## Why not two full string types
Every library function, Go binding, template, map key and JSON field takes a `String`. A second type of equal rank needs a conversion at each of them, and a wrong choice is found late. As a *working view* that is made for an algorithm and turned back at its end, it has the use without that cost. Swift and Rust have one string type with several views.

## To find out before an ADR
- Graphemes: own tables in `rt` (no third-party dependency allowed there today) or a library module; size in the binary; a yearly Unicode update
- Cost of `take(n)` in code points against a slice (ASCII fast path)
- Normalisation (`é` as one or two code points are unequal, as on the JVM): in scope or `golang.org/x/text` by import
- `Regex` ranges and `format` widths follow the units above; both can be decided with this ADR

## Kotlin's own API as the model (owner, 2026-12-25)
The owner agrees with this direction and points to Kotlin 2.5: `kotlin.text.unicode` (experimental, `@ExperimentalUnicodeApi`, since 2.5; our compiler is 2.4.21, ours is our own source, so we write it ourselves).

- `value class CodePoint(val code: Int) : Comparable<CodePoint>` with `isLetter()`, `isDigit()`, `category`, `uppercase(): String`, `uppercaseCodePoint()`, ...
- on `String` / `CharSequence`: `codePointAt(index): CodePoint`, `codePointBefore`, `codePointCount(start, end)`, `offsetByCodePoints(index, offset): Int`, `codePointIterator(index)`, `asCodePointSequence()`, `forEachCodePoint { }`
- on `StringBuilder`: `appendCodePoint`, `insertCodePointAt`, `setCodePointAt`, `deleteCodePointAt`
- `CodePointRange`, `CodePointProgression`, `Char.toCodePoint()`, `Int.toCodePoint()`
- nothing for graphemes or normalisation

All positions there are UTF-16 indexes; ours are byte indexes. We write our own version now and take names and signatures where they fit; the move to Kotlin 2.5 is P-514.
