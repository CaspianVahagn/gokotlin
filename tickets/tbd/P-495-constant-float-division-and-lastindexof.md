# P-495 · Constant `Float` division is a `Double`; `lastIndexOf("")`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; `docs/research/2026-12-stdlib-audit/README.md` |

## Goal
Two silently wrong results are right.

## Evidence (0.19.0-alpha)
**Silently wrong.** `println(1f / 3)`, `1f / 3f` and `val x: Any = 1f / 3; x is Float` print `0.3333333333333333` and `false`; Kotlin prints `0.33333334` and `true`. Variables are right (`val a = 1f; a / 3`): the constant expression reaches an `any` as an untyped Go constant, so it is a `float64`.
`"abc".lastIndexOf("")` is 3, Kotlin 2; `"".lastIndexOf("")` is 0, Kotlin -1.

## Scope
- in: every constant `Float` expression (`+ - * / %`, unary, `const val`, nested, in a template, `listOf`, a `vararg`, an `Any`), rounded to 32 bits at each step as Kotlin does; the same question for constant `Short`, `Byte`, `Char`, `Long`, `UInt` in an `Any` (`is`, `==`)
- in: `lastIndexOf` of an empty string, with and without a start index; `substringBeforeLast("")` and `substringAfterLast("")`, which call it
- check: `replaceFirstChar { }`, `trimStart { }`, `trimEnd { }` on a string with invalid UTF-8 (found by reading, `adr-strings.md`): a wrong width, `replaceFirstChar` may slice past the end

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin for the expressions above
- [ ] Generated Go is readable: inline loops or a `slices` / `maps` / `strings` call, no leftover calls of inlined functions, no reflection
- [ ] `docs/dialect.md` tables, `not-supported.md` and the guide pages of the docs site list what exists now
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
