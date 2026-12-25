# P-504 · `String.format` and `Regex`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; `docs/research/2026-12-stdlib-audit/README.md` |

**Not before the owner has decided** on the ADR questions of the research (`docs/research/2026-12-stdlib-audit/`, owner 2026-12-25): no implementation and no experiment that contradicts an ADR.

## Goal
Texts are formatted and matched as in Kotlin, on Go's `fmt` and `regexp`.

Research: `docs/research/2026-12-stdlib-audit/adr-strings.md`, A4 (`Regex`: RE2 syntax; what Go reads differently is reported) and A5 (`format`: constant format only). Two steps: `format`, then `Regex`.

## Scope
- `format`: the Java format string with a constant is translated at compile time (`%d`, `%5.2f`, `%s`, `%x`, `%05d`, `%-5s`, `%,d`, `%%`, `%n`); what has no Go form is a diagnostic. `%.2f` rounds half up in Java and half to even of the binary value in Go: compare and document or correct
- `Regex`: `matches`, `containsMatchIn`, `find`, `findAll`, `replace` (also with a lambda, `$1`), `split`, `groupValues`, `destructured`, `toRegex()`, `RegexOption.IGNORE_CASE`. Go's RE2 has no lookaround and no back references: a constant pattern with them is a diagnostic, any other throws `PatternSyntaxException`'s counterpart at run time
- a constant pattern is compiled once (package variable)
- ADR: this reverses "no `Regex`, no `format`" of the dialect

## Acceptance criteria
- [ ] The probes below give the result of JVM Kotlin (`docs/research/2026-12-stdlib-audit/audit.py`), except where the ticket names a documented difference; a golden holds them, with empty input, the failing case and its exception
- [ ] ADR with the differences between Java's and Go's syntax
- [ ] Generated Go is readable: inline loops or a `slices` / `maps` / `strings` call, no leftover calls of inlined functions, no reflection
- [ ] `docs/dialect.md` tables, `not-supported.md` and the guide pages of the docs site list what exists now
- [ ] Docs site pages brought up to date, limits that no longer hold removed, examples run (owner request 2026-12-25): `../gokotlinDocs/src/content/docs/guide/strings.mdx`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Probes that fail with 0.19.0-alpha (13)
```kotlin
"a1b2".split(Regex("[0-9]"))
"abc".contains(Regex("b."))
"a1b22".replace(Regex("[0-9]+"), "#")
"%d-%s".format(3, "x")
"%.2f".format(1.005)
"%05d|%-5s|%5s".format(42, "ab", "cd")
"%x".format(255)
String.format("%d", 3)
"abc".toRegex().matches("abc")
Regex("a(b)c").find("xabcx")?.value
Regex("a(b)c").find("xabcx")?.groupValues
Regex("[0-9]+").findAll("a1b22").map { it.value }.toList()
"abc".matches(Regex("a.c"))
```

## Completion note
