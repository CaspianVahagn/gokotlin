# P-709 · Enum: `name` / `ordinal` as interface members, an entry body that reads its own `val`

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
Both compile, or have a diagnostic with a position that says what to write.

## Evidence
Found by P-705 (probe `/var/tmp/sentinel/p705/noticed`). (1) `interface Named { val name: String }; enum class Impl : Named { I }` used as a `Named` is an internal error (`Impl does not implement Named (missing method Name)`). (2) `A { override val sign = 1; override fun apply(x: Int) = x + sign }` is `unsupported: call of <get-sign>: a property of an enum entry body has no Go form`. (3) `super.hint()` in an entry body is a diagnostic since P-705 (was an internal error); the body of the enum member could be a function that the entry calls.

## Scope
- in: the cases above
- out: other differences of names or enums

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin, normal and `--prod` (or a diagnostic with `.kt:line:col`)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: (1) `ClassCodegen.interfaceNameMembers`: `Name()` / `Ordinal()` where an interface of the program declares them; another type is a diagnostic. (2) a `val` with a constant or a getter that overrides a member is read through the enum's method. (3) stays the diagnostic of P-705, which has the position and says what to write: the body of an enum member is a part of the dispatching method, and a `super` call is rare.
- Deviations: (3) not built.
- Findings: none.
- Verification: goldens `enum_interface_name`, `enum_interface_name_errors`, `enum_entry_own_val` against JVM Kotlin (also `--prod`), goldens with enums.
