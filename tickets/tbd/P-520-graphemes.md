# P-520 · Graphemes: `graphemes()`, `graphemeCount()`, `takeGraphemes(n)`, ...

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | P-516 |
| Route | major |
| Spec | ADR-0061 section 4 |

## Goal
Programs can work with what a reader calls a character: flags, families, accents.

## Scope
- in: `rt/grapheme`: a generator run by hand, generated tables, the official `GraphemeBreakTest.txt` as test, the rules of UAX #29 including GB9c; broken UTF-8 has a defined result
- in: the functions of `gokotlin.text` named in ADR-0061
- in: experiment E3 first (ranges or a trie, size and speed); a gate check that no other package of `rt` imports `rt/grapheme`, so a program without graphemes pays nothing
- in: how to update the tables for a new Unicode version, in `docs/`
- out: display width, normalisation, rules of a language
- the last of the text tickets (owner)

## Acceptance criteria
- [ ] Expected output from JVM Kotlin, except where the ADR names a difference; goldens with ASCII, `"é"` in both forms, a flag, a family emoji and broken UTF-8
- [ ] Generated Go is readable, no reflection
- [ ] `docs/dialect.md`, `not-supported.md` and `../gokotlinDocs/src/content/docs/guide/strings.mdx` brought up to date, examples run
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
