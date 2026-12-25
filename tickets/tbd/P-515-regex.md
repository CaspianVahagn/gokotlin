# P-515 · `Regex` on Go's `regexp`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | — |
| Route | scout |
| Spec | ADR-0062, ADR-0061; `docs/research/2026-12-stdlib-audit/adr-strings.md` A4 |

## Goal
Texts are matched with Kotlin's `Regex`, in Go's syntax.

## Scope
- in: ADR-0062, points 1 to 7: `matches`, `containsMatchIn`, `find`, `findAll`, `replace` (`$1`, a lambda), `replaceFirst`, `split`, `groupValues`, `groups`, `destructured`, `matchEntire`, `toRegex()`, `Regex.escape`, `RegexOption`, and the `String` functions that take a `Regex`
- in: a scanner of the pattern for what Go reads differently, in the compiler (constants) and in `rt/regex` (run time), with one table of test cases for both
- in: measure compile time of the pattern (package variable or lazy) and the binary size
- out: lookaround, back references, another engine (owner)

## Acceptance criteria
- [ ] The probes: `"a1b2".split(Regex("[0-9]"))`; `"abc".contains(Regex("b."))`; `"a1b22".replace(Regex("[0-9]+"), "#")`; `"abc".toRegex().matches("abc")`; `Regex("a(b)c").find("xabcx")?.value`; `Regex("a(b)c").find("xabcx")?.groupValues`; `Regex("[0-9]+").findAll("a1b22").map { it.value }.toList()`; `"abc".matches(Regex("a.c"))`
- [ ] Expected output from JVM Kotlin, except where the ADR names a difference; goldens with ASCII, `"é"` in both forms, a flag, a family emoji and broken UTF-8
- [ ] Generated Go is readable, no reflection
- [ ] `docs/dialect.md`, `not-supported.md` and `../gokotlinDocs/src/content/docs/guide/strings.mdx` brought up to date, examples run
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
