# P-842 · `?:` as an operand of a calculation

| Field | Value |
|---|---|
| Stage / WP | S9 |
| Depends on | P-830 |
| Route | major |
| Spec | see scope |

## Goal
`(a ?: b) + c` compiles whatever `a` is, and gives what the JVM gives.

## Scope
Reproduced with 0.22.1-alpha, internal error, the Go does not compile:

```kotlin
fun main() { val x = 2; val n = (x.takeIf { a -> a != 10 } ?: 42) + 10; println(n) }           // cannot convert _t1 (variable of type *int) to type int
fun main() { val x = 7; if ((x.takeIf { it > 3 } ?: 42) % 2 == 1) println("odd") }             // the same
fun main() { var a = 0; val m = (emptyList<Int>().minOrNull() ?: (run { if (run { a = 3; true }) return; a } % 1000)) to 1.0; println(m) }
// cannot convert struct{}{} (value of type struct{}) to type int
```

- These work with 0.22.1: `x.takeIf { } ?: 42` alone, `println((x.takeIf { } ?: 42) % 10)`, `takeUnless`, `Long`, an expression body, `val y = x.takeIf { }; (y ?: 42) % 10`, `xs.firstOrNull { } ?: 42`. So the place of the expression decides, not only its form
- in: the cause; `Int`, `Long`, `Double`, `Boolean`, `String`, value classes; left and right operand; comparison, argument, template, index, condition, `return`
- in: the third program, a `return` inside the right side, may have another cause; `s2p0679` and `s2p0938` of `compareJvm -Pseed=2`

## Acceptance criteria
- [ ] Golden with the forms above; the output is the one of the JVM, normal and `--prod`
- [ ] `compareJvm -Pseed=2 -Ponly=679,938` shows no difference
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
