# P-697 · A class that is `AutoCloseable` and has `close()` from its own interface is Go that does not compile

| Field | Value |
|---|---|
| Stage / WP | S3 (type system), 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
Such a class has the `Close()` that `AutoCloseable` asks for, or is a diagnostic.

## Evidence
Found by P-696, 2026-12-27 (no `Unit` type argument is needed, so it is a matter of the member names).

```kotlin
interface G { fun close() }
class R : AutoCloseable, G { override fun close() { println("closed") } }
fun main() { val a: AutoCloseable = R(); a.close() }
```

The member is named `Close_None` (in `G` too), the call through `AutoCloseable` is `a.Close()`: "type *R has no field or method Close".

## Scope
- in: the Go name of a member that overrides a stdlib interface member and a member of an interface of the program

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `_None` was the mangling of P-454: `libraryMethodNames` took the `close` of an interface (or base class) whose subclass has a library `close` for an overload beside it. `GoNaming.libraryLinked` now holds every function connected by overriding with a stdlib member that `rt` finds by name; all of them have that name. Diagnostics for `@GoName`, a Go method of the same name with another signature, and two such members of different parameters in one method set. Goldens `stdlib_member_name_group`, `_packages`, `_export`, `_rejected`.
- Deviations from ticket/spec: a class with such a pair that was never used as the stdlib interface compiled before and now has `Close` instead of `Close_None` (CHANGELOG).
- Findings / open questions added to docs/open-questions.md: none; tickets P-698 (done), P-699.
- Verification: see the sentinel report.
