# P-517 · `toCodePoints()` and `concatToString()` of a `List<Char>`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | — |
| Route | scout |
| Spec | ADR-0061 section 3 |

## Goal
Algorithms by position have O(1) access to code points.

## Scope
- in: `String.toCodePoints(): List<Char>` (`[]rune(s)`), `List<Char>.concatToString()` (`string(cps)`)
- in: `codePoints(): List<Int>` of `gokotlin.text` goes (**Breaking**); `runes()` and `runeCount()` stay

## Acceptance criteria
- [x] Expected output from JVM Kotlin, except where the ADR names a difference; goldens with ASCII, `"é"` in both forms, a flag, a family emoji and broken UTF-8
- [x] Generated Go is readable, no reflection
- [x] `docs/dialect.md` brought up to date, examples run (golden); `not-supported.md` and the docs site pages: text handed to the sentinel (not edited in this lane)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: `String.toCodePoints(): List<Char>` (`[]rune(s)`), `concatToString()` of a `List<Char>` and of a `CharArray` (also `(from, to)`) and `String(chars)` (`string(cps)`), in `kotlin/text/Strings.kt`. **Breaking:** `codePoints()` of `gokotlin.text` is gone; `runes()` and `runeCount()` stay.
- Deviations from ticket/spec: `codePointAt` / `codePointCount` stay in `gokotlin.text` (their move to `kotlin.text.unicode` is P-518).
- Findings: none
- Verification: golden `code_point_view`, `string_order_utf16_explicit` updated; full gate at the end of the batch.
