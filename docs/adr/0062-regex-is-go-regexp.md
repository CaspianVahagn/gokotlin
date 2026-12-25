# 0062 · `Regex` is Go's `regexp`

## Status

Accepted (owner decision 2026-12-25: Go's syntax, no third-party engine). Not implemented yet: P-515. Facts: `docs/research/2026-12-stdlib-audit/adr-strings.md` A4.

## Date

2026-12-25

## Context

`Regex` was out of scope of the first version and never picked up. Go's `regexp` (RE2) matches in linear time and has no lookaround and no back references. `import go.regexp.*` works today and stays the way to Go's own API.

## Decision

1. **`Regex` holds a `*regexp.Regexp`** in a package of its own (`rt/regex`); `MatchResult` holds the text and the index list. The syntax is RE2.
2. **What RE2 lacks is an error that names the construct**: a diagnostic for a constant pattern, `IllegalArgumentException` for one made at run time (lookaround, back references, possessive and atomic groups).
3. **What RE2 reads differently without an error is rejected too**: `[a-z&&[^b]]`, nested classes, `\v`, `(?U)`. Otherwise a pattern copied from the JVM would be silently wrong.
4. **Ranges are byte ranges** (ADR-0061), so `s.substring(m.range)` is right.
5. Replacements use Kotlin's syntax (`$1`, `${name}`, `\$`), translated for Go. `matches()` is a full match, `split` has a loop of its own.
6. Empty matches, `.`, `$`, `\s` follow Go; the differences are documented.
7. Left out with a diagnostic: `find(input, startIndex)`, `matchAt`, `matchesAt`: Go has no public API that keeps the meaning of `^` and `\b`.

## Consequences

- A pattern cannot make a program hang. Some JVM patterns have to be rewritten.
- To measure in P-515: when a constant pattern is compiled (package variable or lazy) and the binary size.

## Alternatives rejected

- **A third-party engine with the full syntax:** a dependency, and patterns that can take exponential time (owner).
- **Translating Java's syntax:** much code, twice (compiler and `rt`), and the missing constructs stay missing.
- **Only `go.regexp`:** ordinary Kotlin does not compile.
