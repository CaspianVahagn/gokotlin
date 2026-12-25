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
- [x] The probes: `"a1b2".split(Regex("[0-9]"))`; `"abc".contains(Regex("b."))`; `"a1b22".replace(Regex("[0-9]+"), "#")`; `"abc".toRegex().matches("abc")`; `Regex("a(b)c").find("xabcx")?.value`; `Regex("a(b)c").find("xabcx")?.groupValues`; `Regex("[0-9]+").findAll("a1b22").map { it.value }.toList()`; `"abc".matches(Regex("a.c"))`
- [x] Expected output from JVM Kotlin, except where the ADR names a difference; goldens with ASCII, `"é"` in both forms, a flag, a family emoji and broken UTF-8
- [x] Generated Go is readable, no reflection
- [x] `docs/dialect.md`, `not-supported.md` and `../gokotlinDocs/src/content/docs/guide/strings.mdx` brought up to date, examples run
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

2026-12-25. `Regex`, `MatchResult`, `MatchGroup` are the types of the new package `rt/regex`; `RegexOption` is an rt enum of it. `RegexLowering` (before the inliners) checks constant patterns, makes them `regex.Constant`, and writes `m.range` as `first..last`. The scanner is in `RegexPattern` and `rt/regex/pattern.go` with the table `rt/regex/testdata/patterns.tsv`.

Measured: a constant pattern is compiled at first use, not in a package variable (reason and numbers in ADR-0062, consequences). Binary size: hello 2,964,741 B, with `Regex` 2,984,748 B; hello without the `regexp` of `rt/throwable.go` 2,538,684 B (not changed here).

Probes: all eight give the JVM result. Goldens `regex` (expected output of JVM Kotlin except byte ranges and the two rejected run-time patterns), `regex_go`, `regex_rejected`; tests `rt/regex`, `RegexPatternTest`.

Deviations: `MatchGroup` `==` is a diagnostic; `?.range?.first` is the P-440 diagnostic; `Regex.escape` gives Go's `QuoteMeta`. No publish of the docs site.
