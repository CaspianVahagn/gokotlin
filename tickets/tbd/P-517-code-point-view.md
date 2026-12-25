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
- [ ] Expected output from JVM Kotlin, except where the ADR names a difference; goldens with ASCII, `"é"` in both forms, a flag, a family emoji and broken UTF-8
- [ ] Generated Go is readable, no reflection
- [ ] `docs/dialect.md`, `not-supported.md` and `../gokotlinDocs/src/content/docs/guide/strings.mdx` brought up to date, examples run
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
