# P-706 · An exception that overrides `message` as a `String`

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | major |
| Spec | docs/spec/05-exceptions.md, docs/dialect.md (Exceptions) |

## Goal
`override val message: String` (not `String?`) in a class below `Throwable` gives Go that compiles; at the least the diagnostic that other narrower overrides get.

## Evidence
Found by P-693 (probe `/var/tmp/sentinel/p693/message`). Common Kotlin, and an internal error today:
```kotlin
class Bad(val code: Int) : Exception() { override val message: String get() = "code $code" }
fun main() { try { throw Bad(3) } catch (e: Exception) { println(e.message) }; println(Bad(4).message.length) }   // Kotlin: code 3, 6
```
```
gokt: internal error: the compiler generated Go that does not type-check
cannot use b (variable of type *Bad) as rt.Throwable value in argument to rt.InitThrowable: *Bad does not implement rt.Throwable (wrong type for method Message)
```
With `String?` it works (golden `exceptions_more`). For classes of the program a narrower result is the diagnostic `unsupported` (docs/dialect.md: "Go has no covariant results"); this one slips past it.

## Scope
- in: `message` as `String`, as an accessor, a `val` and a constructor property (`class Bad(override val message: String) : Exception(message)`); `cause` as a non-null type; read with the static type of the class and of `Throwable`
- out: other overrides with a narrower type, when they already work

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `lower/NarrowedThrowableLowering.kt` (after `NotNullTypes`): the getter of an override of `message` / `cause` with another Go type than Throwable's gets the type of Throwable's property (`Message() *string`, `Cause() rt.Throwable`), each call is cast back to the declared type, a default getter becomes a getter with a body. Overrides that compiled before are not touched. Diagnostics: an interface that declares the narrower type (`ClassCodegen.mismatch`), `override lateinit var`. Goldens `exception_message_string`, `exception_message_library`.
- Deviations from ticket/spec: the uncaught case was compared by hand (probe `/var/tmp/sentinel/p706/main`), a golden cannot end with an uncaught exception.
- Findings: P-707, P-708.
- Verification: the two goldens, the related goldens of enums and exception classes, `:compiler:backend:test`, `:compiler:driver:test`; comparison with JVM Kotlin normal and `--prod`.
