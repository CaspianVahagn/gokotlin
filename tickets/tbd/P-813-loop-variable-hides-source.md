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
- [ ] Same output as the JVM for all forms, normal and `--prod`
- [ ] Goldens without such names do not change
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-808 (2026-12-29); the same with 0.21.0-alpha.

## Completion note
