# P-519 · `utf16Length()` and the conversion of UTF-16 offsets

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | — |
| Route | drone |
| Spec | ADR-0061 section 7 |

## Goal
Positions can be exchanged with LSP, JavaScript and the JVM.

## Scope
- in: `gokotlin.text`: `utf16Length()`, `utf16OffsetOf(index)`, `indexOfUtf16Offset(offset)`, next to `compareToUtf16`; Go in `rt/strutil`, table-driven tests
- in: an offset inside a character gives its start, one outside throws `IndexOutOfBoundsException`

## Acceptance criteria
- [ ] Expected output from JVM Kotlin, except where the ADR names a difference; goldens with ASCII, `"é"` in both forms, a flag, a family emoji and broken UTF-8
- [ ] Generated Go is readable, no reflection
- [ ] `docs/dialect.md`, `not-supported.md` and `../gokotlinDocs/src/content/docs/guide/strings.mdx` brought up to date, examples run
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
