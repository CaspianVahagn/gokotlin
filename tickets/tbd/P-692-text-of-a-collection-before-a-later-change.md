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
- [ ] Golden with the output of JVM Kotlin, normal and `--prod`
- [ ] No golden changes unless its value can change in between
- [ ] Definition of Done (CLAUDE.md) satisfied
