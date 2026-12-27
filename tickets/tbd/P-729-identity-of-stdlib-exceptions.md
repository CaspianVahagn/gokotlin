# P-729 · `===` and a set of a stdlib exception type are refused

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md |

## Goal
`e === x` where `e: Exception`, and `setOf<Throwable>(..)`, compile and behave as on the JVM.

## Evidence
Found by P-727 (also with exception classes): `catch (e: Exception) { println(e === Err) }` is `unsupported: identity comparison === of kotlin.Exception, Err (only references of classes and interfaces of the user's code)`;
`setOf<Throwable>(a, b)` is `unsupported: @GoIntrinsic of setOf: set element type kotlin.Throwable`. `==` works.

## Scope
- in: `===` / `!==` with an operand of a stdlib exception type; a set or map key of an exception type, or a diagnostic that names the way out
- out: `===` of a `GoError` (by design, Q162)

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- P-738 (a stdlib exception as a map key) was merged into this ticket.
- `e === Missing` with `e: Exception` and `object Missing : Exception("missing")` belongs to it (docs check, 2026-12-27).
