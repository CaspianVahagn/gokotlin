# P-490 · `==` of two `Short?` / `Byte?` is Go that does not compile

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`x == y` and `x != y` of `Short?` and `Byte?` (both nullable, or one of them) compile and compare as in Kotlin.

## Evidence (reproduced with 0.19.0-alpha, found by P-487)
`fun a(x: Short?, y: Short?): Boolean = x == y` is `int(x) == int(y)`: `cannot convert x (variable of type *int16) to type int`; the same for `Byte?` and for `z == w` with `z: Short?`, `w: Short`.
`Char?`, `UShort?` and `UByte?` are right (`rt.EqPtr`).

## Scope
- in: `==`, `!=`, `when (x) { y -> }` of `Short?` / `Byte?` with a nullable and a non-null operand, also in the `equals` of a data class
- out: —

## Acceptance criteria
- [x] goldens with the output of JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

2026-12-25. fir2ir compares `Short` / `Byte` as `x?.toInt() == y?.toInt()`. New pass `lower/NarrowEqualityLowering.kt` (after `NotNullTypes`) takes the `toInt()` calls away where an operand is such a safe call and both have the same type, so the comparison is `rt.EqPtr` / `rt.EqVal` as for `Char?`. `<`, `in`, `when` and data class `equals` checked. Golden `equality_short_byte` (output of JVM Kotlin). One difference to the JVM, left out of the golden: JVM Kotlin 2.4.21 does not evaluate `nextB()` in `nextB() == nul()` (`Byte` against a null `Byte?`); gokotlin evaluates both, left to right.

Verification: `goldenTest` 796 passed, `:compiler:backend:test`, `:cli:test`, `launcherCheck`, `-p gradle-plugin check`, all green.
