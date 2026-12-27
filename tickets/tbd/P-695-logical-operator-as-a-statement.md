# P-695 · `a && b` as a statement is refused

| Field | Value |
|---|---|
| Stage / WP | S1 (core language), 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md |

## Goal
`cond && f()` and `cond || f()` whose value nothing uses compile.

## Evidence
Found by P-666, 2026-12-27, the same with 0.20.0-alpha. All valid Kotlin:

```kotlin
fun a(): Boolean { println("a"); return true }
fun main() { a() && a(); a() || a() }
```

`error: unsupported: when with origin ANDAND` (`OROR` for `||`). A diagnostic, not wrong Go. `val x = a() && a()` compiles.

## Scope
- in: the statement form, also as the last statement of a `Unit` lambda or a branch: `if a() { a() }`, `if !a() { a() }`; an operand whose evaluation does nothing leaves no code

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied
