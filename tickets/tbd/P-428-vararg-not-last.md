# P-428 · A `vararg` that is not the last parameter is a Go slice parameter in place (EV-005)

| Field | Value |
|---|---|
| Stage / WP | post-0.15, findings of the eva-ui-task-manager demo (gogpu/ui) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md; eva-ui-task-manager `docs/gokotlin-findings.md` |

## Goal
`fun row(vararg tokens: Style, onClick: (() -> Unit)? = null, block: Ui.() -> Unit)` compiles: a non-last `vararg` is a plain `[]T` parameter in its position, and the call builds the slice literal (a spread `*xs` copies as for a last vararg).

## Scope
- in: the construct below, its neighbours named in the acceptance criteria
- out: other findings of the same app (their own tickets P-425..P-434)

## Repro / context
```kotlin
fun row(vararg tokens: String, onClick: () -> Unit) {}
fun main() { row("a", "b") {} }
```
Today: `unsupported: vararg parameter that is not the last one of row (a Go variadic parameter is last; S1-06)`. Every Kotlin builder DSL with options uses this shape; eva's markup DSL has eight positional `Style` slots as a workaround (EV-004/EV-005).

Source: eva-ui-task-manager `docs/gokotlin-findings.md` (full text, diagnostic, workaround site `// EV-NNN`). Q rows: Q1082.

## Acceptance criteria
- [ ] golden `vararg_not_last`: trailing lambda, named arguments after the vararg, spread, empty call, defaults, overload with a last vararg, generic `vararg T`, a member and an extension
- [ ] exported functions: the Go signature is the slice parameter (export golden, `api.txt` form documented); a last vararg stays Go variadic
- [ ] dialect.md / S1-06 row updated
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
