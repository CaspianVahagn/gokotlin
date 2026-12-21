# P-432 · `StringBuilder.append` of `Long`, `Double`, `Float`, `Boolean`, `Any?`, `CharSequence?` (EV-006)

| Field | Value |
|---|---|
| Stage / WP | post-0.15, findings of the eva-ui-task-manager demo (gogpu/ui) |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md; eva-ui-task-manager `docs/gokotlin-findings.md` |

## Goal
`sb.append(42L)` and the other Kotlin `append` overloads compile, writing what Kotlin writes (`strconv.AppendInt` etc. into the builder, `toString()` text for `Any?`, `null` for null).

## Scope
- in: the construct below, its neighbours named in the acceptance criteria
- out: other findings of the same app (their own tickets P-425..P-434)

## Repro / context
Today only `append(String)`, `append(Int)`, `append(Char)` exist. Also check `insert`, `appendLine` of the same types.

Source: eva-ui-task-manager `docs/gokotlin-findings.md` (full text, diagnostic, workaround site `// EV-NNN`). Q rows: Q1089.

## Acceptance criteria
- [ ] golden `stringbuilder_append_kinds` with each overload, chaining (Q82 form) and the Kotlin text of `Double` (`1.0`, `NaN`, `1.0E10`)
- [ ] the eva workaround can be removed (say which `// EV-NNN` site; the sentinel updates the app)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-21
- Summary: `stdlib/src/kotlin/text/StringBuilder.kt` has six more `append` overloads, each a statement intrinsic: `Long` (`strconv.FormatInt(x, 10)`), `Double` and `Float` (`rt.FormatDouble` / `rt.FormatFloat`, the helpers the string templates use, so `1.0`, `NaN`, `1.0E10` print as Kotlin), `Boolean` (`strconv.FormatBool`), `Any?` (`$1` as is: an `Any?` argument of an intrinsic is already its printed text, `argFor`, which gives `null` for null; a second `rt.ToString` doubled it) and `CharSequence?` (`rt.StrString`, a `CharSequence` being the Go string, P-422).
- Deviations from ticket/spec (+ ADR link): `appendLine` and `insert` overloads of the other types are not added (the ticket's "also check" found them missing; not in its acceptance). Q1102.
- Findings / open questions added to docs/open-questions.md: Q1102 (appendLine / insert overloads), Q1103 (a `CharSequence?` local is unsupported: `unsupported: type kotlin.CharSequence?`). Q1089 moved to docs/close_questions.md (resolved).
- EV workaround: `/home/caspian/development/gokotlin/eva-ui-task-manager/src/main/kotlin/eva/sys/Format.kt:15` (`// EV-006`, `sb.append(whole.toString())`) can become `sb.append(whole)`. The app is not touched here.
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=stringbuilder_append_kinds` -> PASS (golden `tests/golden/stringbuilder_append_kinds/`: `42 1.0 NaN 1.0E10 1.5 true 7 null [1, 2] null end` and length 49; chaining; generated `.go` reads `strconv.FormatInt`, `rt.FormatDouble`, `rt.FormatFloat`, `strconv.FormatBool`, `rt.ToString(x)`, `rt.StrString(p)`).
