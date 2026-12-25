# P-504 · `String.format` with a constant format

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | — |
| Route | scout |
| Spec | ADR-0063; `docs/research/2026-12-stdlib-audit/adr-strings.md` A5 |

## Goal
`"%.2f".format(x)` gives the text of JVM Kotlin with `Locale.ROOT`.

## Scope
- in: ADR-0063, points 1 to 5; `"...".format(args)` and `String.format(...)`; `%s %d %c %b %x %o %f %e %n %%`, widths, flags `- 0 + ,`, `%2$s`
- in: a check of every rejected form with its position and message
- out: a format that is not constant, `Locale`, `Regex` (P-515)

## Acceptance criteria
- [ ] The probes below give the result of JVM Kotlin (`docs/research/2026-12-stdlib-audit/audit.py`), except where the ticket names a documented difference; a golden holds them, with empty input, the failing case and its exception
- [ ] Generated Go is readable: inline loops or a `slices` / `maps` / `strings` call, no leftover calls of inlined functions, no reflection
- [ ] `docs/dialect.md` tables, `not-supported.md` and the guide pages of the docs site list what exists now
- [ ] Docs site pages brought up to date, limits that no longer hold removed, examples run (owner request 2026-12-25): `../gokotlinDocs/src/content/docs/guide/strings.mdx`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Probes that fail with 0.19.0-alpha (5)
```kotlin
"%d-%s".format(3, "x")
"%.2f".format(1.005)
"%05d|%-5s|%5s".format(42, "ab", "cd")
"%x".format(255)
String.format("%d", 3)
```

## Completion note
