# P-667 · `val a = ::top; a == null` is Go that does not compile

| Field | Value |
|---|---|
| Stage / WP | S1, 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md |

## Goal
A comparison of a non-null function value with `null` compiles.

## Evidence
Found by P-663, 2026-12-26; the same in 0.20.0-alpha. `fun top(x: Int) = x; fun main() { val a = ::top; println(a == null) }` is `declared and not used: a`: the answer `false` is written without the read of `a`, and the variable is not marked as unread. The same with an instance of a class compiles.

## Acceptance criteria
- [x] Golden: `==` / `!=` with `null` of a `val` that holds a reference, a lambda and a bound reference, as the only use of the `val`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
2026-12-27.

- A null test of a value whose type is never nil in Go (a function that is not nullable, a number, a `String`, an array) is a constant. A variable that is read and nothing else gives `false` / `true` and counts as unread (`_ = a`); any other operand is evaluated, `rt.Const(f(), false)`. `IrToGo.neverNil`, `nullTestOperand`.
- `x == null` of a `lateinit` array was `operator EQEQ on kotlin.Array` and compiles too. A class or a list keeps its `h == nil`.
- Goldens `function_compared_with_null`, `function_compared_with_null_places` (not `function_null_test`: Go takes `_test.go` for a test file); the output is JVM Kotlin's.
