# P-417 · String order is UTF-8 byte order by design; explicit UTF-16 and code-point helpers in the stdlib

| Field | Value |
|---|---|
| Stage / WP | pre-beta (open-questions decisions, owner 2026-12-19) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (Strings, D-rule on String = Go string); decisions/numbers or strings page |

## Goal
Owner decision 2026-12-19: Go's UTF-8 byte order (= Unicode code-point order) stays the meaning of `<`, `compareTo`, `sorted()` on `String`; code that needs Kotlin/JVM's UTF-16 order says so explicitly.

## Scope
- in: document the difference (it shows only between a character above U+FFFF and one in U+E000..U+FFFF) in dialect.md, the docs site and CHANGELOG Won't fix; a stdlib extension in `gokotlin.text` (or the util package the owner prefers): `String.compareToUtf16(other)`, a `Utf16Order` / `utf16Comparator` for `sortedWith`, and code-point helpers if missing (`codePointAt`, `codePoints()`, `codePointCount`); implementation in rt with a byte fast path (identical result unless a 4-byte sequence or U+E000..U+FFFF is involved). First verify the finding (from the P-408 agent) with a golden that shows the two orders differ.
- out: changing the default order (rejected by the owner).

## Solution (decided with the owner 2026-12-19)
rt `CompareUTF16(a, b string) int`: compare bytes up to the first difference; if neither differing rune is >= U+E000 the byte order is the answer, otherwise compare the UTF-16 units of the two runes.

## Acceptance criteria
- [ ] golden `string_order_utf16_explicit`: `"\uFFFF" < "\uD83D\uDE00"` (default, Go order) vs `compareToUtf16` (JVM order), `sortedWith(utf16Comparator)`
- [ ] rt table test incl. invalid UTF-8; dialect + docs site + CHANGELOG Won't fix entry for the default
- [ ] Definition of Done (CLAUDE.md) satisfied
