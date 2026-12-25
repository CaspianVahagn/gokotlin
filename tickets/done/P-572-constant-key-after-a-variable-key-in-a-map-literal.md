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
- [x] Goldens for the evidence, output equal to JVM Kotlin; changed existing goldens are only literals of this form
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: `codegen/ConstantKeys` (new, the rule of P-540 moved out of `IrToGo` and made general) finds the constant keys of a map literal that Go could store out of the order of the source, or reject as written twice, and `IrToGo.variableKeys` writes them as `rt.Variable(k)` (`rt.Variable[int64](1)` where Go would infer another type). The value of a key is known for numbers, `String` (also `A + "b"` and templates), `Char`, `Boolean`, enums, ordinals and defined Go scalars. An entry whose value is computed (a call, a variable, a new slice or object) keeps its text: Go stores those in order. A value that goes into an interface does not count as computed: Go's compiler replaces a variable there by the constant it holds.
- Also fixed: a constant `Boolean` key or two spellings of one `String` written twice (Go that does not compile); a key written twice whose earlier value has an effect (was a diagnostic, now both run).
- Not affected, text unchanged: sets, keys that are key structs or value classes (their constructors are calls), hashed maps, literals with constant keys alone.
- Tests: golden `map_literal_constant_keys`, equal to JVM Kotlin, normal and `--prod`; a probe with 86 lines (every key type, top-level literals, nested literals, effects) is equal too. No other golden has a literal of this form. `go_scalar_map_keys.go` was out of date since the merge of P-497 and is regenerated.
- Docs site: not changed in this lane (shared sources in `../gokotlinDocs`); the text for its pages is in the report to the sentinel.
