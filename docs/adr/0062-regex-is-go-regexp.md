# 0062 · `Regex` is Go's `regexp`

## Status

Accepted (owner decision 2026-12-25: Go's syntax, no third-party engine). Implemented: P-515. Facts: `docs/research/2026-12-stdlib-audit/adr-strings.md` A4.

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
- **A constant pattern is compiled at its first use** (P-515), not in a package variable: `regex.Constant` keeps the compiled form in a map and gives a new `Regex` each time, so a program pays nothing at start and for patterns it never uses, and two `Regex` stay two values as on the JVM. Measured on a Ryzen 3700X: compiling a usual pattern 4 us (100 package variables: 0.4 ms at every start), the cache 69 ns and 8 bytes each time the construction runs, one short match 147 ns. A top-level `val` is still compiled once, at start.
- **Binary size** (linux/amd64, `go build`): a hello world 2.96 MB, the same with one `Regex` 2.98 MB. `regexp` is in every program that imports `rt` already, through one package variable of `rt/throwable.go` (without it the hello world is 2.54 MB).
- A `range` of a match or a group is its two bounds at the place of the call, as ranges are no Go values (P-440). `==` of two `MatchGroup` is a diagnostic.
- Left to run time although the pattern is a constant: an error of syntax that the scanner does not look for (an unbalanced parenthesis, `\p{Alpha}`, a repeat count above 1000).

## Alternatives rejected

- **A third-party engine with the full syntax:** a dependency, and patterns that can take exponential time (owner).
- **Translating Java's syntax:** much code, twice (compiler and `rt`), and the missing constructs stay missing.
- **Only `go.regexp`:** ordinary Kotlin does not compile.
