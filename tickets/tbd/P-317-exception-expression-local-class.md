# P-317 · `: Exception(<expression>)` supertype call; local classes (RW-04, RW-07)

| Field | Value |
|---|---|
| Stage / WP | post-POC (gokt-realword findings RW-04, RW-07, from P-313) |
| Depends on | — |
| Route | major (class lowering) |
| Spec | docs/dialect.md (exceptions, classes), S3-17 |

## Goal
A Throwable subclass may compute its message in the supertype call, and a class declared in a function either works or has a message that says what to do.

## Problem
RW-04:
```kotlin
class ApiException(val status: Int, val errors: List<String>) : Exception(errors.joinToString("; "))
// error: unsupported: DelegatingConstructorCall
```
`Exception(message)` with a plain parameter works.

RW-07: `fun f() { class Case(val a: Int) }` is `unsupported: local class Case (... S3-17)`. Test tables are where users reach for one.

## Scope
- in RW-04: any expression (calls, string templates, `?:`, other constructor parameters) as the argument of the `Exception` / `RuntimeException` / `IllegalStateException` / user Throwable superclass call, also `cause`. Evaluation order: before the property initialisers, as on the JVM (document if different).
- in RW-07: lift a local class that captures nothing to a file-private top-level type (name mangled with the function name). A local class that captures locals: diagnostic "move it to the top level or pass the values as constructor parameters". Decide in the ticket; if lifting is too costly, at least change the message (no spec id as the only hint).
- out: local classes capturing locals (unless trivial).

## Deliverables
- lowering changes; goldens `exception_super_expression`, `local_class` (or the diagnostic test in DriverTest updated)
- docs/dialect.md + docs site (`guide/` exceptions and classes pages)

## Acceptance criteria
- [ ] the `ApiException` above compiles, `e.message` is the joined text, `e.status` works, catch by type works
- [ ] a non-capturing local class compiles and runs (or: documented decision + new message, CHANGELOG won't-fix row for lifting)
- [ ] Definition of Done (CLAUDE.md) satisfied
