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
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification:
