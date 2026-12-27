# P-703 · Results that differ from the JVM: field initialisers of the default value, a `val` override of an enum entry, `valueOf` of a nested enum, inherited test hooks

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md |

## Goal
Each program prints what JVM Kotlin prints, or the difference is decided by the owner.

## Evidence
Found by the triage of Q216, Q331, Q1151 and Q1280, 2026-12-27.

1. `open class B { init { fill() }; open fun fill() {} }; class D : B() { var n = 0; var s: String? = null; var f = false; override fun fill() { n = 7; s = "x"; f = true } }`: `D()` has `7 x true` on the JVM, which leaves out an initialiser that is the default of its type; gokt `0 null false`.
2. `enum class E { A { override val title = run { println("compute"); "a" } }; abstract val title: String }; println(E.A.title); println(E.A.title)`: the JVM prints `compute` once, gokt at every read.
3. `class Outer { enum class Inner { X } }; Outer.Inner.valueOf("Y")`: message `No enum constant Outer.Inner.Y` on the JVM, `No enum constant Inner.Y` in gokt.
4. `gokt test`: a `@BeforeTest` of an open superclass runs for the inherited `@Test`, not for the `@Test` of the subclass (`SubT : BaseT()`), which then fails.

## Acceptance criteria
- [ ] Goldens with the output of JVM Kotlin for what is fixed
- [ ] Definition of Done (CLAUDE.md) satisfied
