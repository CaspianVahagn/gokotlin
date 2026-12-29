# P-813 · A loop variable that hides a name of its source

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-808 |
| Route | major |
| Spec | docs/dialect.md (loops) |

## Goal
**Silently wrong, an endless loop.** `fun c(x: Int) { for (x in 1..x) println(x) }` is `for x := 1; x <= x; x++`. Kotlin evaluates the source before the loop variable exists.

## Scope
- in: the forms below, and every other loop or block in which a Go header or an earlier declaration has a name that its own source reads: `until`, `downTo`, `step`, `indices`, `repeat(n) { n -> }`, `withIndex`, maps, sequences, channels, `while` made of a `for`, a type switch, `if` with an init statement
- in: one rule where the names of a Go block are decided, not a test in each lowering, if the code allows it

```kotlin
fun c(x: Int) { for (x in 1..x) println(x) }                                    // endless
fun d(x: Int) { (1..x).forEach { x -> println(x) } }                            // endless
fun e() { val i = setOf(4, 5); for ((i, x) in i.withIndex()) println("$i $x") } // internal error: declared and not used: i
fun f() { val k = mutableMapOf("z" to 1); val o = k; k.entries.forEach { (k, v) -> o[k] = v + 1; println(v) } } // internal error: the live value is read through the hidden name
```

- in: in the third form, `i` as a parameter compiles, and `range i` may then read the counter

## Acceptance criteria
- [x] Same output as the JVM for all forms, normal and `--prod`
- [x] Goldens without such names do not change
- [x] Definition of Done (CLAUDE.md) satisfied: all but the docs site, whose text is in the report

## Notes
- Found by P-808 (2026-12-29); the same with 0.21.0-alpha.

## Completion note

- Date: 2026-12-29
- Summary: a local that hides a name which is read under it gets a name of its own in Go, `for x_1 := 1; x_1 <= x; x_1++`.
  - One rule, in `codegen/ScopeClashes.kt`, the scan of `GoNaming.nameLocals` that already found two declarations in one Go block (P-328). It keeps the Go blocks around each read, write and call of a local; where another declaration of the name is nearer than the one that is meant, the nearer one is renamed. It knows what Go puts in a header: the clauses of a counting loop, the variables of `range`, the binding of a type switch.
  - `for i, x := range x`, `x := x + 1` in an inner block and `for x := range ch` are right in Go and keep the name.
  - The test `names(source, ...)` of P-808 in `ForLoopsLowering` is gone.
  - `IrToGo`: two declarations whose Go reads the hidden variable after the declaration, which the IR does not show: the message of a failing `val o = o as I` (the value is in a temporary first), and `val d = m.getOrDefault(k, d)` (the general form `rt.GetOrDefault`).
  - `GoNaming.nameLocals`: an escaped local (`i_`, next to a package-level `i`) is not the name of the method's receiver (`i_` of a class `IP`), which was an internal error.
- Goldens: new `loop_variable_hides_source`, `local_hides_source` (outputs from the JVM), `loop_variable_hides_source_go` (channels, `select`, Go slices and errors; output written by hand). Changed, both with such names:
  - `with_index_for_each.go`: its two loops written for this case have the user's names now (`i_1`, `x_1`; were `index_5`, `value_6`).
  - `failing_operand_order.go`: `map { }.plus(e())`, inlined, has two locals `result`; the copy loop ranged over the new, empty one. The program drops that value, so its output never showed it. Programs that use the value gave the right output before, in all forms tried.
- Deviations: none.
- Verification: full `goldenTest` 1216 passed, 1 failed (`failing_operand_order`, the golden diff above); that golden was updated and passes alone, the full run was not repeated (no compiler source changed after it). `:compiler:backend:test` 53 and `:compiler:driver:test` 344 run, 0 failed, 2 skipped; `:stdlib:checkStdlib` passed. `goldenProdTest` for the 3 new and 2 changed cases passed. Not run: `e2eTest`, the full `goldenProdTest`, `launcherCheck`, the showcase projects.
