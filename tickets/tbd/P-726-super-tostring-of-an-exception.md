# P-726 · `super.toString()` in an exception class is refused

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md |

## Goal
`override fun toString() = "X " + super.toString()` of an exception class prints what JVM Kotlin prints (without the package).

## Scope
- in: `super.toString()` where the superclass is one of the standard library's exception classes, or a class of the program that does not override `toString`
- out: —

## Evidence
Found by P-708 (probe `/var/tmp/sentinel/p708/a`): `open class Base : Exception("b") { override fun toString() = "Base<" + super.toString() + ">" }` is ``unsupported: super call `super.toString()` of a member outside of the user's code``. The call would be `b.ExceptionBase.String()`, which is the text of `Throwable.toString` with the kind of the object.

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied
