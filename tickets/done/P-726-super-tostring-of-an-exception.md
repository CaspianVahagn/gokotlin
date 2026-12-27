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
- [x] Golden with the output of JVM Kotlin, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `ClassCodegen.inheritedSuperMember`: a `super` call of `toString` / `equals` / `hashCode` / `message` / `cause` that no class of the program above has is what the class of `this` has: an exception calls its `rt`
  base (`String()` of `ThrowableBase` is `Throwable`'s text and does not ask the override), an enum reads the name table, any other class uses the new `rt.IdentityString` / `rt.IdentityHashCode` / `==`. A class
  whose identity text is printed this way keeps its `rt.RegisterClassName`. Also done for ordinary, enum and interface-only classes (same step).
- Deviations: none.
- Findings: P-727 (`object : Exception`), P-728 (identity of classes without fields). Still refused, with line and column: these `super` calls in a value class, in a companion object, and in a default argument of a method of an open exception class.
- Verification: goldens `super_to_string`, `super_to_string_library` with the output of JVM Kotlin (normal and `--prod` by the comparison script); 285 goldens and debug cases with exceptions or `super` calls, `:compiler:backend:test` and `:compiler:driver:test`, `go vet` / `go test` in rt: all pass.
