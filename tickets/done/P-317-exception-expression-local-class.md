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
- [x] the `ApiException` above compiles, `e.message` is the joined text, `e.status` works, catch by type works
- [x] a non-capturing local class compiles and runs (or: documented decision + new message, CHANGELOG won't-fix row for lifting)
- [x] Definition of Done (CLAUDE.md) satisfied (docs site: edits handed to the sentinel, not published from the tree copy)

## Completion note
- Date: 2026-12-15
- Summary: RW-04: the statement lowering turns an argument of the delegating constructor call that is no Go expression (`errors.joinToString("; ")`, `?:`, `if` / `when`, `try`, `buildString { }`) into statements in front of the call; `ClassCodegen.delegationHead` only took `IR_TEMPORARY_VARIABLE`s as such, so the call was not found and reached the statement codegen (`unsupported: DelegatingConstructorCall`). It now takes every top-level statement before the first top-level `IrDelegatingConstructorCall` as the evaluation of its arguments (Kotlin allows no statement before it), for the stdlib exception superclass (`rt.InitThrowable`, also the `cause`), a superclass of the program (`initAppEx(..)`) and `this(...)` alike. JVM order: arguments, superclass constructor, then the property initialisers and `init` blocks (golden `exception_super_expression` checks it with side effects). RW-07: new `LocalClassLowering` (first after `GoPackageQualifierLowering`, before both inliners) lifts a local class that captures nothing (`LocalClasses.capture`: reads/writes of outer values incl. `this` and receivers, local function calls/references, outer type parameters in any type, a capturing local superclass) to its file as a private class; Go name = enclosing declaration + class name via `NestedClasses.registerLocal` (`tableCase`, `tableCase_2` on a clash), Kotlin name kept (`toString`, `Kind()`, `simpleName`). Lifting before the inliner keeps one class for a lambda of an inline function (no orphan type of an inlined copy: `private fun made() = run { class Made(..); Made(1) }` works). A capturing local class keeps the P-240 error, reworded: ``local class Denied reads `k` of the enclosing function: move it to the top level or pass the values as constructor parameters``.
- Deviations from ticket/spec (+ ADR link): none. Lowering order change recorded in `Phases.kt` (spec 01 allows reordering). No ADR.
- Findings / open questions added to docs/open-questions.md: Q785 (lifting capturing local classes), Q786 (pre-existing silent miscompile: enum secondary constructor `this(<statements>)` skips the primary's `init`).
- Verification: goldens `exception_super_expression` (new), `local_class` (new), `local_class_unsupported` (rewritten for capturing classes, `.err` with the 8 capture kinds) PASS; 61 existing class / exception / object / enum / nested / try goldens PASS; `./gradlew :compiler:driver:test --tests '*DriverTest*'` green (two local-class tests updated to capturing classes).

