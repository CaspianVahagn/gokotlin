# 0020 · `s[i]` on a String is the `Char` that starts at byte `i`

## Status

Accepted (P-12 part 2, Q80, Q104; owner decision on D7). Amended by [ADR-0061](0061-text-bytes-code-points-graphemes.md): a number of characters counts code points (P-516).

## Date

2026-12-02

## Context

D7 made `String` a Go `string` with `length` counted in bytes and `s[i]` "a byte, documented": `String.get` returned `Byte` (`int8(s[i])`). Two rows record the cost. Q80: `s[i] == 'a'` does not type-check and printing `s[i]` shows a number, while `for (c in s)` and `first()` / `last()` give code points, so the API had two units in one type-safe surface. Q104: `val String.firstChar get() = this[0]` and every Kotlin idiom that uses `s[i]` as a character fail with `Return type mismatch: expected Char, actual Byte`.

## Decision

**`s[i]` returns a `Char` (a Go `rune`): the code point that starts at byte index `i`**, as `utf8.DecodeRuneInString(s[i:])` gives it. It is `strutil.CharAt(s, i)`, which reads `s[i]` first (an index out of range is the Go runtime error that already becomes `IndexOutOfBoundsException`, S4-03) and returns the byte directly when it is ASCII, so the common case costs one comparison. A continuation byte or an invalid sequence gives U+FFFD. `length`, `substring`, `indexOf` and every index stay in bytes: D7's byte counting is unchanged, only the type of the element read changes.

## Alternatives considered

- **A `Char` made of the byte (`rune(s[i])`).** Cheapest and Kotlin-typed, but a non-ASCII start byte (`0xC3`) becomes `'Ã'`, a wrong character that looks right. Rejected.
- **Keep `Byte` (D7 as it was).** Exact about what Go indexing is, but `s[i] == 'a'`, `when (s[0])`, `s[i].code` and `isDigit`-style idioms cannot be written; programs would use `substring(i).first()`. Rejected: the dialect is meant to run ordinary Kotlin.
- **Index in code points.** Kotlin-exact for BMP text but makes `s[i]` O(n) and inconsistent with `length` / `substring`. Rejected (D7).

## Consequences

- `s[i] == 'a'`, `when (s[0]) { 'a' -> }`, `s[i].code`, `this[0]` in extensions work. Code that wanted the raw byte uses `s.bytes()[i]`.
- `s[i]` on non-ASCII text is a code point only at a start byte; walking `for (i in 0 until s.length)` visits continuation bytes as U+FFFD. Code that counts characters uses `for (c in s)` or `runes()`.
- `docs/dialect.md`, plan D7 and the `String.get` stub say so; golden `string_index_char`; `strings_utf8` output changed (`104`, `-61` became `h`, `é`).
