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
- [ ] A fuzz test: `s.take(n) + s.drop(n) == s` for every text, broken bytes included
- [ ] Expected output from JVM Kotlin, except where the ADR names a difference; goldens with ASCII, `"é"` in both forms, a flag, a family emoji and broken UTF-8
- [ ] Generated Go is readable, no reflection
- [ ] `docs/dialect.md`, `not-supported.md` and `../gokotlinDocs/src/content/docs/guide/strings.mdx` brought up to date, examples run
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
