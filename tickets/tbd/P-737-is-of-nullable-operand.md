# P-737 · `x is F` of an operand that is statically `F?` is refused

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md |

## Goal
A type test that is only a null test compiles.

## Evidence
Found by P-719, 2026-12-27 (probe `/var/tmp/sentinel/p719/c`): `fun f(t: F?) = t is F` (also `!is`, `when (t) { is F -> ; null -> }`, and the same with `StringBuilder?`, `Regex?`) is
`unsupported: instanceof from F? to F (the operand must be Any or an interface / open class of the user's code ...)`.

The same for a cast that the smart cast has made redundant or impossible (sentinel review, 2026-12-27): `val a: Any = StringBuilder("a"); (a as StringBuilder).append("b"); a as? StringBuilder` is `safe cast from kotlin.text.StringBuilder to kotlin.text.StringBuilder`, `a as? Regex` and `a as Regex` likewise (`as?` of a program class to itself works). Kotlin only warns (`Cast is redundant`, `This cast can never succeed`); the JVM gives the value, null and a ClassCastException.

## Scope
- in: `is` / `!is` / `when` branches of a final class or stdlib identity class whose operand is its nullable form (`t != null`)
- in: `as` / `as?` of an operand whose static type is a final class, to the same class (the value) or to another one (null / ClassCastException); program classes and stdlib identity classes
- out: —

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied
