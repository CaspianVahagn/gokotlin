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
- [x] Expected output from JVM Kotlin, except where the ADR names a difference; goldens with ASCII, `"é"` in both forms, a flag, a family emoji and broken UTF-8
- [x] Generated Go is readable, no reflection
- [x] `docs/dialect.md` brought up to date, examples run; `not-supported.md` and `../gokotlinDocs/src/content/docs/guide/strings.mdx`: text handed to the sentinel (not edited in this lane)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: `rt/grapheme` (`rules.go`: the rules of UAX #29 as a state machine, with GB9c; `tables.go`: generated; `grapheme.go`: `All`, `Count`, `Take`, `Drop`, `TakeLast`, `DropLast`,
  `BoundaryBefore`, `BoundaryAfter`), the generator `rt/internal/graphemegen`, and the eight functions in `gokotlin.text` (`stdlib/src/gokotlin/Text.kt`), each one a Go call.
- E3 and what the ADR left open (Unicode 17.0, the ends of the boundary functions): [ADR-0061](../../docs/adr/0061-text-bytes-code-points-graphemes.md) section 4. Tables as 1371 runs, 5,484
  bytes; a hello program grows by 8 KB (trie: 20 KB, twice as fast outside ASCII).
- No use, no cost: `TestNoOtherPackageImportsTheTables` (rt) and `only the grapheme functions import the package with the tables` (`IntrinsicTest`).
- Update of the tables: [docs/unicode-update.md](../../docs/unicode-update.md).
- Deviations: none. A local named `grapheme` is `grapheme_` in the generated Go, as `regex` and `strutil` are renamed.
- Findings: none.
- Verification: golden `graphemes` (also `--prod`); `go test` in `rt`: the 766 official cases against every function, 100,000 random texts with broken UTF-8, clusters of 300,000 characters; the
  output of the golden program equals the JVM's (functions over the regex `\X`) except for byte lengths; 2 million random texts give the clusters of `uax29` v2.7.0 (outside the
  repository). The JVM (25, Unicode 16) differs in 13 of 2267 texts, where Unicode 17.0 decides otherwise: 9 official cases (U+2701, Burmese, Balinese and Khmer conjuncts) and 4 random texts with a
  Balinese conjunct. Full gate at the end of the batch.
