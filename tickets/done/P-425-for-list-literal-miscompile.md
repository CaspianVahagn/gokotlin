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
- [x] golden `for_list_literal_mixed_temps` (the repro plus variants: `rows[0].id`, a nested `mapOf`, a `setOf`, an `arrayOf`) runs and prints as Kotlin
- [x] the root cause is named in the completion note; neighbouring lowerings with the same temporary/loop-variable pattern are checked (`while`, `forEachIndexed` literal, `withIndex`)
- [x] the eva workaround can be removed (say which `// EV-NNN` site; the sentinel updates the app)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-21
- Summary: **Root cause:** `ExpressionToStatementLowering.whileLoop` treated the condition of every `IrWhileLoop` as a test made before each iteration. A Go `range` loop of ForLoopsLowering (`GOKT_RANGE_VALUE` / `_KEY` / `_PAIR`) keeps its *collection* in that slot. When the collection needed statements of its own, the lowering produced `while (true) { <stmts>; if (!coll) break; body }` and kept the range origin. IrToGo then read `true` as the collection and the first body statement (the temporary) as the loop variable: `for _, _t1 := range true { if !([]any{_t1, ...}) { break } ...`. ForLoopsLowering already spills a collection that holds a block or a `when` (`noControlFlow`), so only the statements the expression lowering makes on its own hit this. The trigger is an element spilled for evaluation order: an index or property read before a later element that runs code (`xs[0]` before `Note(...)`, Go leaves the order of the read and the call unspecified). Hence "either trigger alone is fine": `xs[0]` alone has no later call, and a constructor alone has no read to spill. The nested `listOf` is incidental; any later call does it. **Fix:** a range loop's collection is evaluated once, before the first element, so its statements now go before the loop (`out += condPre`) and the loop keeps the lowered collection (`_t1 := xs[0]; for _, o := range []any{_t1, NewNote([]string{"a"})}`). The `while (true)` form stays for real loop conditions. **Neighbours checked** (golden `for_list_literal_mixed_temps`, every variant runs and prints as Kotlin): `rows[0].id`; a nested `mapOf`; a `mapOf` literal as the collection (RANGE_PAIR); `setOf` (RANGE_KEY); `arrayOf`; `sequenceOf` (`slices.Values`); `withIndex()` (RANGE_PAIR, same fix); `forEachIndexed` / `forEach` (the inliner gives the literal a temporary, a counting loop / range over it, already correct); a `while` whose condition holds the literal (re-evaluated every iteration, still the `while (true)` form: `while 2 ticks 3`); evaluation once and in order (`tick a`, `tick b`, then the body); an element read before a later element mutates it (`1`, `11`); destructured pairs; a labeled loop with `continue@` / `break@`; a nested loop whose temporary reads the outer loop variable; a loop in an `if` branch, in a lambda and in a top-level initializer; the eva shape (nullable elements, an object, `Detail(app.rows[0].proc.pid)`). Counting loops (`RANGE_FOR`, `_GUARDED`) cannot hit this: ForLoopsLowering spills every bound that is not stable (constants, `val` reads, operators on those). `do`/`while` loops are unaffected.
- Eva workaround: `src/test/kotlin/eva/AppTest.kt` (`// EV-011`, `everyLayoutAndOverlayBuildsAndLaysOut`): the `val overlays` can be inlined into the `for` again.
- Deviations from ticket/spec (+ ADR link): the Go keeps the temporary the evaluation-order rule needs (`_t1 := xs[0]` before the loop), so it is not literally `range []any{xs[0], ...}` as the ticket's goal writes it. Without the temporary, Go could read `xs[0]` after `NewNote(...)` runs. No ADR.
- Findings / open questions added to docs/open-questions.md: none (Q1080 moved to close_questions.md)
- Verification: `./gradlew goldenTest -Pcase=for_list_literal_mixed_temps` pass (dev, and `goldenProdTest -Pcase=` pass); `./gradlew goldenTest goldenProdTest :compiler:backend:test` pass (goldenTest 694 passed, 0 failed; goldenProdTest 681 passed, 13 skipped (library/export cases, ADR-0057), 0 failed; backend unit tests green). No existing golden `.go` changed. gofmt and vet are stages of the golden runner. The rest of the gate is left to the sentinel.
