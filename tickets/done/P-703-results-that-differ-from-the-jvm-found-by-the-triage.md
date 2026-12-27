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
- [x] Goldens with the output of JVM Kotlin for what is fixed
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: (1) `ClassLowering.dropDefaults`: an initialiser that is the default of its type (`isDefault`: a constant `0`, `0.0` but not `-0.0`, `false`, null) is no store where the constructor of a superclass, an `init` block or another initialiser ran before; the same in a lazy companion and an enum entry. (2) a `val` override of an enum entry with an initialiser that is no constant is a package variable of the entry (`isEntryVariable`). All variables of entries have their value in the declaration now, so that other package variables can read them; the Go `init()` sets only those behind code of the enum or entry, or whose initialiser leads back to them (`entryValueCycle`). (3) `valueOf` names a nested enum in full. (4) `TestLowering.classHooks`: the hooks of superclasses and interfaces run, in the order of JUnit 5 (checked with JUnit 5.11 on the JVM).
- Deviations: the initialiser of (2) runs at the start of the program, as every other value of an enum (Q89, Q191), on the JVM when the enum is first used.
- Findings: Q1151 and Q1280 closed, Q216 row 3 and the hooks of Q331 done. New ticket P-711 (an inherited `@Test`).
- Verification: probes against JVM Kotlin (also `--prod`); goldens `field_default_initialiser`, `enum_entry_val_once`, `test_hooks_inherited` (new).
- Changed goldens (650 cases with classes, equality, enums, flows or tests were run with the compiler of P-700 to P-704): a store of a default value gone in `companion_init_errors`, `go_iface_delegation_packages`, `inherited_generic_member`, `object_argument_order`, `prod_one_impl`, `type_parameter_bounded_value`; variables of enum entries set in their declaration in `enum_entry_body_lowered`, `enum_entry_state`; the full name in `enum_value_of_table`, `nested_class`. The output changed only in `enum_value_of_table` (`Outer.Inner.#1`, as on the JVM).
