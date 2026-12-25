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
- [ ] Expected output from JVM Kotlin, except where the ADR names a difference; goldens with ASCII, `"é"` in both forms, a flag, a family emoji and broken UTF-8
- [ ] Generated Go is readable, no reflection
- [ ] `docs/dialect.md`, `not-supported.md` and `../gokotlinDocs/src/content/docs/guide/strings.mdx` brought up to date, examples run
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
