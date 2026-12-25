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
- [x] Expected output from JVM Kotlin, except where the ADR names a difference; goldens with ASCII, `"é"` in both forms, a flag, a family emoji and broken UTF-8
- [x] Generated Go is readable, no reflection
- [x] `docs/dialect.md` brought up to date, examples run (golden); `not-supported.md` and the docs site pages: text handed to the sentinel (not edited in this lane)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: `utf16Length()`, `utf16OffsetOf(index)`, `indexOfUtf16Offset(offset)` in `gokotlin.text`; Go in `rt/strutil/utf16.go` with table tests. The ends (`length`, `utf16Length()`) are inside the range.
- Deviations from ticket/spec: none
- Findings: none
- Verification: golden `utf16_offsets`, `go test ./strutil`; full gate at the end of the batch.
