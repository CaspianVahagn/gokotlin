# P-518 · `CodePoint` and the names of `kotlin.text.unicode`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | P-517 |
| Route | scout |
| Spec | ADR-0061 section 2 |

## Goal
Source that uses the names of Kotlin 2.5 compiles where the meaning is the same.

## Scope
- first: experiment E4 (`typealias CodePoint = Char` beside `fun CodePoint(code: Int)`, `@OptIn` in user code, the IDE probe). If it fails: no `CodePoint`, report
- in: the names listed in ADR-0061; `codePointAt` and `codePointCount(a, b)` move from `gokotlin.text`; an index is a byte index
- out: `CodePoint.size`, `isBasic`, `isSupplementary`, surrogate functions: they must be a compile error

## Acceptance criteria
- [x] Expected output from JVM Kotlin, except where the ADR names a difference; goldens with ASCII, `"é"` in both forms, a flag, a family emoji and broken UTF-8
- [x] Generated Go is readable, no reflection
- [x] `docs/dialect.md`, `not-supported.md` and `../gokotlinDocs/src/content/docs/guide/strings.mdx` brought up to date, examples run
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

2026-12-25. Probe E4 passed: `typealias CodePoint = Char` compiles beside `fun CodePoint(code: Int)`, a user file needs `@OptIn(ExperimentalUnicodeApi::class)` (the stdlib got `RequiresOptIn` and `OptIn`, `stdlib/src/kotlin/OptIn.kt`), and the IDE probe (`goktProbe` of `ide-golden-unicode_names`) reports nothing. The names of ADR-0061 are in `stdlib/src/kotlin/text/unicode/CodePoint.kt`; `rt/strutil/codepoints.go`.

Goldens `unicode_names` (expected output compared with a JVM run over Java's code point functions, as Kotlin 2.4.21 has no `kotlin.text.unicode`; broken UTF-8 is gokotlin only), `unicode_names_rejected`; `string_order_utf16_explicit` changed for the move.

Deviations: a callable reference (`::CodePoint`) is the usual diagnostic for a stdlib function. `codePointAt`, `codePointCount` and `codePointBefore` exist on `String` only, not on `CharArray` or `StringBuilder`. No publish of the docs site.
