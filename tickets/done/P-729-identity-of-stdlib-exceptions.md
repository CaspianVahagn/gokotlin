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
- [x] Golden with the output of JVM Kotlin, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `exceptionIdentity` in `IrToGo.kt` (Go `==`; `any(a) == any(b)` against a user interface; `rt.Same` where both may be null); `isHashKey` in `TypeMapper.kt` takes stdlib exception types (`rt.HashSet` / `rt.HashMap`). A generic declaration that keeps its set of `T` to itself compiles as before (`keysInSignature`).
- Deviations from ticket/spec: none. A generic declaration that shows a set or map of `T` is reported for an exception type argument (its type was refused before too).
- Findings / open questions added to docs/open-questions.md: P-741. A data class with a stdlib exception property is still no key (`hashCode` of the property: P-730).
- Verification: goldens `exception_identity_keys` (output of JVM Kotlin, normal and `--prod`), `exception_key_generic`, `go_error_identity_ref` (message).
