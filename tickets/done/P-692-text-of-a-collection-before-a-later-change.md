# P-692 · The text of a collection in a template is made after a later part has changed it

| Field | Value |
|---|---|
| Stage / WP | S1, 0.21.0-alpha |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md (Evaluation order) |

## Goal
Each part of a string template or of a `+` chain is turned into text before the next part runs, as in Kotlin/JVM.

## Evidence
Found by P-673 (also in 0.20.0-alpha). **Silently wrong.**
```kotlin
val xs = mutableListOf(1)
println("$xs ${xs.add(2)}")       // Kotlin: [1] true      Go: [1, 2] true
val m = mutableMapOf(1 to 2)
println("$m ${m.remove(1)}")      // Kotlin: {1=2} 2       Go: {} 2
```
`xs.add(2)` as a value is the statement `xs = append(xs, 2)` in front of the concatenation, and `rt.ToString(xs)` stays behind it. With a `val` or a property that may be null (`"${b.xs} ${b.xs?.add(1)}"`) the temporary holds the pointer, not the text. An object with its own `toString` (`"$c ${c.up()}"`) is right, because both are Go calls in order.

## Scope
- in: templates, `String.plus` chains; lists, sets, maps, arrays in them; a class whose `toString` reads what a later part changes when that part is hoisted (`"$c ${xs.add(c.n)}"`)
- out: more temporaries where no later part can change the value: the Go of all other templates stays

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin, normal and `--prod`
- [x] No golden changes unless its value can change in between
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `ExpressionToStatementLowering.operands` puts the text of an operand of a template (or of `String.plus`) into the temporary when the statements that later operands put in front of the expression may change it. New `backend/lower/TextOrder.kt`: `TextChange` (can the text of a value of this type change) and `Writes` (do these statements, and the functions they call, write anything but objects they made themselves). `OwnLocals`: a local that alone holds its list, map or array of values that never change is changed by its own calls only, so an unknown call behind it needs no temporary. Goldens `template_text_order`, `template_text_order_shared`.
- Deviations from ticket/spec (+ ADR link): a `toString` with a side effect is kept in order only where its class is known: P-693.
- Checked next door, already right: several arguments (`f("$xs", xs.add(2))`, also named and with defaults), `StringBuilder.append(xs).append(xs.add(2))`, `buildString`, `xs.toString() + xs.add(2)`, `listOf(xs.size, xs.add(2), xs.size)`, `mapOf(xs.toString() to xs.removeAt(0))`, comparisons and arithmetic of `size` around a change, `to` and `Triple`, `format`. The `toString()` of a data class that holds the list was wrong in a template and is fixed.
- Findings / open questions added to docs/open-questions.md: none; tickets P-693, P-694.
- Verification: 559 golden/debug cases (all with a template or a `+` chain of texts, and the new ones) pass, the new ones also with `goldenProdTest`; `:compiler:backend:test :compiler:driver:test :compiler:frontend-bridge:test :stdlib:checkStdlib` pass; `launcherSync` changes nothing. Not run here: the full `goldenTest`, a benchmark. The docs site is updated with the batch.
