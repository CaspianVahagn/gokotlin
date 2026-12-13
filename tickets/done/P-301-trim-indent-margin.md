# P-301 · `String.trimIndent()` and `trimMargin()` (raw-string JSON, SQL, templates)

| Field | Value |
|---|---|
| Stage / WP | found 2026-12-13 while verifying multi-dollar strings (owner: "gaps may be fixed as well") |
| Depends on | — |
| Route | scout |
| Spec | docs/spec/03-stdlib.md (String API); CLAUDE.md conventions (stdlib: inline Kotlin first) |

## Goal
`"""...""".trimIndent()` and `.trimMargin()` / `.trimMargin("#")` compile with Kotlin's exact semantics.

## Scope
- in: `trimIndent`, `trimMargin(marginPrefix = "|")`, `prependIndent`, `replaceIndent` if cheap; a constant receiver (a raw literal without templates) is folded at compile time to the trimmed Go string constant, a non-constant receiver calls an inline Kotlin implementation (or `rt/strutil`)
- in: today `error: Unresolved reference 'trimIndent' on receiver of type 'String'`
- out: —

## Acceptance criteria
- [x] golden `string_trim_indent`: constant raw strings (folded: the Go is a plain string literal / Go raw string), templates inside (`$$"""..."""` with `$${x}`), blank first/last lines, tabs vs spaces, `trimMargin` with default and custom prefix; output equals JVM Kotlin (compare by hand with the Kotlin docs examples)
- [x] `docs/dialect.md` String API, docs site `guide/strings`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Blocks the readable-JSON docs examples (`$$"""{ ... }""".trimIndent()`), see golden `multi_dollar_strings`.

## Completion note
- Date: 2026-12-13
- Summary: `trimIndent`, `replaceIndent`, `trimMargin(marginPrefix = "|")` and `prependIndent` in `stdlib/src/kotlin/text/Strings.kt` as `@GoIntrinsic` calls of new `rt/strutil` functions (`TrimIndent`, `ReplaceIndent`, `ReplaceIndentByMargin`, `TrimMargin`, `PrependIndent`; port of Kotlin's `Indent.kt`). A call on string constants is folded in `IrToGo.indentConstant` (next to `radixConstant`, P-181) to a Go string constant, computed by the Kotlin functions themselves; a blank margin prefix is not folded and throws at run time. Golden `string_trim_indent`; rt unit test `TestIndentFunctions`; `docs/dialect.md` String API.
- Deviations: docs site page `guide/strings` not touched (the tree copy excludes `../gokotlinDocs`); left to the sentinel.
- Findings: Q736 (a `val` local holding a constant is not folded), Q737 (docs site page and `pnpm run publish` still to do).
- Verification: `goldenTest -Pcase=string_trim_indent`, `string_whitespace`, `strings`, `string_api_more`, `stdlib_string_gaps` -> pass; `:stdlib:checkStdlib` -> pass; `(cd rt && go vet ./... && go test ./strutil)` -> pass.
