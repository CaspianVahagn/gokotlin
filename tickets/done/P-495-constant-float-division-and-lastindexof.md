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
- [x] Golden with the output of JVM Kotlin for the expressions above
- [x] Generated Go is readable: inline loops or a `slices` / `maps` / `strings` call, no leftover calls of inlined functions, no reflection
- [x] `docs/dialect.md` tables, `not-supported.md` and the guide pages of the docs site list what exists now
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

- Date: 2026-12-25
- Summary: a constant `Float` expression that goes into `Any` / `Any?` / `Number` (also `equals`) is converted (`float32(1.0 / 3)`, `IrToGo.isGoConstant` + `typedForAny`); a comparison of two `Float` constants converts its arithmetic. `lastIndexOf` of a `String` that is not a non-empty constant is `strutil.LastIndex` (empty string: the start of the last code point, -1 in an empty string); new `lastIndexOf(string, startIndex)` (`strutil.LastIndexFrom`). `trimStart` / `trimEnd` / `replaceFirstChar` count 1 byte for an invalid UTF-8 byte (`strutil.RuneWidth`; before, they panicked with a slice out of range). Goldens `constant_float_any`, `string_last_index_empty`, `string_trim_invalid_utf8` (no JVM counterpart); rt `TestRuneWidth`, `TestLastIndex`. Constant `Short`, `Byte`, `Char`, `Long`, `UInt` in an `Any` were right already.
- Deviations from ticket/spec (+ ADR link): the `lastIndexOf(String, startIndex)` overload did not exist and was added. `take` / `drop` / index units unchanged.
- Findings / open questions added to docs/open-questions.md: none (noticed bugs are in the hand-off report)
- Verification: full `goldenTest` 802 passed, 4 golden diffs that are the intended new Go (`comparator_typed_keys`, `stdlib_followups_q1047`, `stdlib_gaps_q610`, `string_indices_trim_predicate`), updated and passing; `:compiler:backend:test`, `:stdlib:checkStdlib`, `launcherCheck` pass; `rt` gofmt, `go vet`, `go test ./...` pass.
