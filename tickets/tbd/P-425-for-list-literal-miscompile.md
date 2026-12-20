# P-425 · `for` over a `listOf(...)` literal with a temporary and a nested collection literal compiles to `range true` (EV-011)

| Field | Value |
|---|---|
| Stage / WP | post-0.15, findings of the eva-ui-task-manager demo (gogpu/ui) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md; eva-ui-task-manager `docs/gokotlin-findings.md` |

## Goal
A `for` over a list literal whose elements need a temporary and a nested collection literal compiles to valid Go: `for _, o := range []any{xs[0], NewNote([]string{"a"})}`.

## Scope
- in: the construct below, its neighbours named in the acceptance criteria
- out: other findings of the same app (their own tickets P-425..P-434)

## Repro / context
```kotlin
class Note(val lines: List<String>)
fun main() {
    val xs = listOf(7)
    for (o in listOf<Any>(xs[0], Note(listOf("a")))) println(o)
}
```
Today: `for _, _t1 := range true { if !([]any{_t1, NewNote([]string{"a"})}) { break } ... }`, then `undefined: o`. `gokt build` exits 0, and `go build` fails. Either trigger alone is fine. The list-literal-in-`for` lowering and the temporary extraction for `xs[0]` mix up the loop variable and the condition.

Source: eva-ui-task-manager `docs/gokotlin-findings.md` (full text, diagnostic, workaround site `// EV-NNN`). Q rows: Q1080.

## Acceptance criteria
- [ ] golden `for_list_literal_mixed_temps` (the repro plus variants: `rows[0].id`, a nested `mapOf`, a `setOf`, an `arrayOf`) runs and prints as Kotlin
- [ ] the root cause is named in the completion note; neighbouring lowerings with the same temporary/loop-variable pattern are checked (`while`, `forEachIndexed` literal, `withIndex`)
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
