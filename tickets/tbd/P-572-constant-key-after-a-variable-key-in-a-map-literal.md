# P-572 · A constant key after a variable key in a map literal loses its value

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening), 0.20.0-alpha |
| Depends on | P-540 |
| Route | scout |
| Spec | docs/spec/04, ADR-0004, ADR-0024 |

## Goal
**Silently wrong.** `mapOf(k to "x", 1 to "y")[1]` is `"y"`, also when `k` is 1.

## Evidence (found by P-540; 0.19.0-alpha has it too)
```kotlin
fun main() {
    val k = "a".length
    println(mapOf(k to "x", 1 to "y")[1])       // Kotlin y, gokotlin x
    println(mapOf(1 to "x", k to "y")[1])       // y, y
    val s = "a".repeat(1)
    println(mapOf(s to 1, "a" to 2)["a"])       // Kotlin 2, gokotlin 1
}
```
The Go is `map[int]string{k: "x", 1: "y"}`. Go's compiler stores the entries with a constant key and value first and the computed ones after them, so the constant is overwritten.

## Scope
- in: `mapOf` / `mutableMapOf` and the other literals with keys that are `Int`, `String`, `Char`, `Boolean`, enums or value classes over them: where a constant key follows a key that is
  not constant. P-540 has the rule for defined Go scalars (`IrToGo.variableKeys`, `rt.Variable(1): "y"`); an alternative is `m[1] = "y"` after the literal
- in: only where the two can be equal and the values matter: sets and literals with constant keys alone keep their text

## Acceptance criteria
- [ ] Goldens for the evidence, output equal to JVM Kotlin; changed existing goldens are only literals of this form
- [ ] Definition of Done (CLAUDE.md) satisfied
