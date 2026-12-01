# S2-09 · Preconditions: `require`, `check`, `error`, `TODO`

| Field | Value |
|---|---|
| Stage / WP | S2.7 (plan) |
| Depends on | S4-02 |
| Route | drone |
| Spec | docs/spec/05-exceptions.md#try-lowering; docs/spec/03-core-language.md#inline-first-stdlib-s2 |

## Goal
Provide `require`, `requireNotNull`, `check`, `checkNotNull`, `error`, `TODO`, `assert`-free preconditions that throw the matching Kotlin exceptions.

## Scope
- in: `require(cond)`/`require(cond) { msg }` → `IllegalArgumentException`; `check` → `IllegalStateException`; `error(msg)` → `IllegalStateException` (`Nothing`); `TODO()`/`TODO(reason)` → `NotImplementedError` (`Nothing`)
- in: `requireNotNull`/`checkNotNull` returning the non-null value (reference types; primitives after S3-09)
- in: lazy message lambda inlined, evaluated only on failure
- in: `Nothing` return typing: call ends the Go block with `panic` (D10); smart cast after `require(x != null)`
- out: exception types/hierarchy → S4-01; `throw`/`try` → S4-02; `assert` (JVM flag-dependent) not supported; contracts beyond smart-cast need S3-08

## Deliverables
- `stdlib/src/kotlin/Preconditions.kt` (new) – inline functions throwing `rt` exceptions
- `tests/golden/preconditions.kt` + `.out` + `.go` (new) – caught failures printed
- `tests/golden/precondition_panic.kt` + `.panic` (new) – uncaught `error()`, trace references `.kt:line`
- `tests/golden/todo_nothing.kt` + `.out` (new) – `Nothing` in expression branch

## Acceptance criteria
- [ ] `require(x > 0) { "bad $x" }` → `if !(x > 0) { panic(...IllegalArgumentException("bad "+...)) }`; no `require` call
- [ ] Message lambda not evaluated when condition holds (`.out` side-effect probe)
- [ ] `val s: String = error("boom")` compiles; no unreachable code or missing-return Go error
- [ ] `TODO()` message `An operation is not implemented.` matches Kotlin
- [ ] Uncaught failure: stack trace includes `precondition_panic.kt:<line>` of the call site, not the stdlib
- [ ] Generated `.go` contains no call to the inlined stdlib function(s) and no closure for inlined lambdas
- [ ] `./gradlew goldenTest` green incl. new cases
- [ ] Definition of Done (plan §0): gofmt clean, `go vet` clean, readable output (Kotlin names kept, temporaries `_t<n>`, no dead code), correct `//line` mapping, `docs/dialect.md` updated if behaviour is user-visible

## Notes
- reuse: S2-01 inlining; exception classes from S4-01
- pitfall: `//line` mapping for inlined stdlib bodies must point to the user call site (check with S0-07)
- pitfall: Go "missing return" and "unreachable code" vet warnings after panic; emit panic as last statement
- pitfall: Unit-returning `require` in expression position emits no temp
- dialect.md: precondition exceptions and messages

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `stdlib/src/kotlin/Preconditions.kt` (new): `require`, `requireNotNull`, `check`, `checkNotNull` (each with and without the lazy message), `error`, `TODO()` and `TODO(reason)`, all `inline` and `throw`-based, with Kotlin's messages. `NotImplementedError` (an `Error`) in `stdlib/src/kotlin/Exceptions.kt` and `rt/throwable.go` (+ `TestNotImplementedError`). The mapping of `kotlin.NotImplementedError` is in `TypeMapper.EXCEPTIONS`. `ExpressionToStatementLowering`: a `Nothing` expression (a `throw`, a `return` or a block that ends in one) ends its statement list, a `throw` used as a value is a statement, and a variable or return of a `Nothing` value is its statement; so `val s: String = error("boom")`, `fun f(): Int = TODO()` and `if (c) x else error(..)` emit the panic as the last statement, with no unreachable code or missing return.
- Deviations from ticket/spec (+ ADR link): the smart cast after `require(x != null)` is not done (no `contract {}` in the stdlib, S3-08; Q138). `requireNotNull` / `checkNotNull` used as a discarded statement on a nullable local is reported unsupported (Q137); the value-used form is in the golden. No ADR: the lowering is within ADR-0008's `Nothing` rule.
- Findings / open questions added to docs/open-questions.md: Q137, Q138
- Verification: `./gradlew goldenTest` (115 passed, 0 failed) with the new cases `preconditions`, `precondition_panic`, `todo_nothing`; `./gradlew check :stdlib:checkStdlib` green; `(cd rt && go test ./...)` green, gofmt/vet clean. Generated Go read: the call sites are `//line` mapped, no stdlib calls and no closures for the inlined lambdas.
