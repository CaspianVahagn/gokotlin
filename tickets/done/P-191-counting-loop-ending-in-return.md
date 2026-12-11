# P-191 · A counting `for` loop whose body ends in `return` is "unsupported: counting loop without its step"

| Field | Value |
|---|---|
| Stage / WP | compiler (loops, ForLoopsLowering / `IrToGo.rangeFor`), found in P-186 |
| Depends on | — |
| Route | major |
| Spec | `compiler/backend/src/main/kotlin/gokotlin/backend/IrToGo.kt` `rangeFor`, `GoktOrigins.RANGE_STEP` |

## Goal
`for (i in xs.indices) { if (...) continue; return i }` compiles: a loop body that always ends in `return` (or `throw`, `break`) keeps a valid Go `for` header.

## Scope
- in: the counting loop (`indices`, `0 until n`, `a..b`) whose step statement was dropped as unreachable after a terminating last statement
- out: —

## Deliverables
- fix in the backend (keep the step in the header even when the body's end is unreachable), golden case `for_indices_body_ends_in_return`

## Acceptance criteria
- [x] this program prints `1` (today: `Main.kt:2:5: error: unsupported: counting loop without its step`):
  ```kotlin
  fun firstGo(lines: List<String>): Int {
      for (i in lines.indices) {
          if (!lines[i].startsWith("go ")) continue
          return i
      }
      return -1
  }
  fun main() { println(firstGo(listOf("a", "go 1.26"))) }
  ```
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
A diagnostic, not a miscompile; the launcher (`BuildFiles.goWorkGo`, P-186) uses `indexOfFirst` instead.

## Completion note
- Date: 2026-12-11
- Summary: the step (and the next test of a guarded loop, Q44) that `ForLoopsLowering` appends to a counting loop's body was dropped by `ExpressionToStatementLowering` as unreachable after a body ending in `return` / `throw` / `break` / `continue` (only when the body needed lowering work, `hasWork`), so `IrToGo.rangeFor` reported "counting loop without its step". `ExpressionToStatementLowering.countingLoopBody` lowers the user statements exactly as before (nothing after a jump) and appends the tail unconditionally; it becomes the Go `for` post statement, which `continue` runs, as Kotlin's `continue` steps to the next element.
- Deviations from ticket/spec (+ ADR link): none.
- Findings / open questions added to docs/open-questions.md: none.
- Verification: `./gradlew goldenTest -Pcase=for_indices_body_ends_in_return` (new: the ticket program prints `1`; `indices`, `0 until n`, `a..b`, `downTo ... step 2`, a guarded `Long.MAX_VALUE` loop, bodies ending in `return`, `throw`, `break`, `continue`, labeled `continue@outer` / `break@outer`) PASS; without the fix the same case fails with 5x "counting loop without its step". Existing `loops`, `loops_bounds_once`, `loops_labels`, `loops_repeat`, `range_overflow`, `list_factory_and_range_map`, `collection_transforms` PASS; `:compiler:backend:test` PASS. No docs change (the dialect never listed this as unsupported).
