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
- [x] Golden with the output of JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `x is F` / `!is` / `when` branches of a `F?` are `x != nil` / `x == nil` (`finalNullTest` in IrToGo.kt, only where no run-time test is made, so a `when` that was a type switch keeps its cases; `ok` for a comma-ok local; `rt.Opt` by `IsNull`). `as` / `as?` of an operand of a final class are decided by the types (`finalClassCast` in IrToGo.kt); the stdlib identity classes are asserted on as program classes are (`operatorTarget`). Also fixed, silently wrong before: `null as Any?` / `as? Any` / `as? I` of a `F?` (and of a nullable enum or value class) was not `== null`, `null as F` passed without the NullPointerException, `null as G?` threw ClassCastException. Golden `type_test_final_class`. Q828 (`x is Segment` of a `Segment?`) is the same cause and is closed.
- Deviations from ticket/spec (+ ADR link): A first version rewrote the tests in a lowering and changed the Go of `when` type switches that compiled before; it was dropped. Exceptions and interfaces need no special cast code (null is the nil interface).
- Findings / open questions added to docs/open-questions.md: none (Q828 closed)
- Verification: probes under /var/tmp/sentinel/p737 compared with JVM Kotlin (normal and --prod); the two new goldens and the related existing ones; :compiler:backend:test, :compiler:driver:test, :compiler:frontend-bridge:test, :stdlib:checkStdlib
