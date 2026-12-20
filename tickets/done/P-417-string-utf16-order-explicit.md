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
- [x] golden `string_order_utf16_explicit`: `"\uFFFF" < "\uD83D\uDE00"` (default, Go order) vs `compareToUtf16` (JVM order), `sortedWith(utf16Comparator)`
- [x] rt table test incl. invalid UTF-8; dialect + docs site + CHANGELOG Won't fix entry for the default
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note (2026-12-20)

- Verified first: golden `string_order_utf16_explicit` shows `"\uFFFF" < "\uD83D\uDE00"` is `true` (Go order) and `compareToUtf16` of the same pair is 1 (JVM order, `"\uFFFF"` is greater). `sorted()` is the Go order too. Not as the ticket assumed: `a.compareTo(b)` as a plain value is `rt.CompareStrings` (the JVM difference, 10178 here), only `a.compareTo(b) < 0` and `<` are Go's; recorded as Q1050, nothing changed.
- `rt/utf16order.go`: `CompareUTF16(a, b) int` (-1, 0, 1): bytes up to the first difference; when neither differing character is U+E000 or above the byte order is the answer, otherwise the runes are compared as UTF-16 units (`CompareStrings`, invalid bytes are U+FFFD; strings that differ in invalid bytes only are ordered by their bytes). `rt/utf16order_test.go`: table (incl. invalid UTF-8 and a truncated sequence, both argument orders) and an all-pairs check against `CompareStrings`.
- `stdlib/src/gokotlin/Text.kt`, package `gokotlin.text` (needs an import): `String.compareToUtf16(other)`, `utf16Comparator` (an inline property: a stdlib top-level `val` has no Go name), `codePointAt(index)` (byte index, D7), `codePointCount(start, end)`, `codePoints()` (inline, `List<Int>`).
- Docs: `docs/dialect.md` (String comparison row), CHANGELOG `Unreleased / New` and the Won't fix row (Dialect and runtime decisions). Docs site: proposed text in the scout report.
- Verification: `(cd rt && go vet ./... && go test ./...)` pass; `goldenTest -Pcase=string_order_utf16_explicit` pass; full `goldenTest` 675 pass.
