# P-516 · `take`, `drop`, `takeLast`, `dropLast` of a `String` count characters; `count()`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | P-495 |
| Route | scout |
| Spec | ADR-0061 section 1; amends Q371 |

## Goal
A number of characters counts code points; no such function cuts one.

## Scope
- in: the four functions (`strutil.Take`, ...), `count()`, `chunked` and `windowed` of a `String` (with P-500); O(1) for `last()`
- in: the warning (ADR-0061): the argument is directly an `indexOf`-like call or a `length`, also plus or minus a constant; decided on the IR
- in: experiments E1 (form and speed of the walk) and E2 (uses in the sample projects) first; Q371 leaves the won't-fix list, **Breaking** in the changelog; ADR-0020 and D7 get "amended by 0061"
- in: `query.filter.dropLast(1)` of eva-ui-task-manager (App.kt:458) is a real case: backspace after `ü`

## Acceptance criteria
- [x] A fuzz test: `s.take(n) + s.drop(n) == s` for every text, broken bytes included
- [x] Expected output from JVM Kotlin, except where the ADR names a difference; goldens with ASCII, `"é"` in both forms, a flag, a family emoji and broken UTF-8
- [x] Generated Go is readable, no reflection
- [x] `docs/dialect.md` brought up to date, examples run (golden); `not-supported.md` and the docs site pages: text handed to the sentinel (not edited in this lane)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: **Breaking** `String.take` / `drop` / `takeLast` / `dropLast` count code points (`strutil.Take`, ..., `rt/strutil/runes.go`, table and fuzz tests); new `count()`, `chunked`, `windowed` (both also with a transform; the transform gets a `String`); `last()` is O(1) (`strutil.LastChar`). Warning for a byte count as argument (`CharCountArguments.kt`, on the IR of the program's files before any lowering; also `lastIndex`). Stdlib and launcher had no `take` / `drop` on a `String` receiver.
- E1 (`go test -bench`, Go 1.27.5, Ryzen 3700X, loaded machine; ns/op slice / range walk / check of the first n bytes): ASCII n=1: 3.2 / 3.3 / 3.2; n=10: 2.8 / 11 / 7; n=1000: 3.6 / 893 / 285. Mixed n=1: 2.9 / 3.3 / 4.1; n=10: 4.2 / 25 / 22; n=1000: 4.1 / 2056 / 1886. The plain `range` walk is taken: under 1 ns per character, the extra check is no gain for mixed text.
- E2 (by reading, `.take` / `.drop` / `.takeLast` / `.dropLast` on a `String` receiver in nats-gokt, gokt-mqqt, goktmark, gokt-realword, eva-ui-task-manager, genki): 3 uses, all `dropLast(1)` (eva `App.kt:458` `query.filter`, the real case; genki `CaptureWriter.kt:40` and `LineWriter.kt:33`, after `endsWith` of an ASCII line break: unchanged). None has an `indexOf` or `length` argument, so no warning fires there; every other use is on a list.
- Deviations from ticket/spec: none. "Q371 leaves the won't-fix list" is a `CHANGELOG.md` edit, left to the sentinel. ADR-0020 and D7 carry "amended by 0061".
- Findings: none
- Verification: golden `take_drop_characters` (JVM Kotlin differs only for the flag and the family, UTF-16), `go test ./strutil` + 40 s fuzz; full gate at the end of the batch.
- Golden files of 10 older cases changed, their output unchanged: `take` / `drop` / `takeLast` / `dropLast` / `last()` of a String are now calls of `rt/strutil` instead of inlined code.
