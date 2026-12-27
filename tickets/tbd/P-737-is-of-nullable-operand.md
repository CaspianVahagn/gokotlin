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

## Scope
- in: `is` / `!is` / `when` branches of a final class or stdlib identity class whose operand is its nullable form (`t != null`)
- out: —

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied
