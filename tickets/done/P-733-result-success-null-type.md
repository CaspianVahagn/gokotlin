# P-733 · `Result.success(null)` where a `Result<T?>` is expected is Go that does not type-check

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md |

## Goal
`Result.success(null)` takes the type argument of the place it goes to.

## Evidence
Found by P-731, 2026-12-27 (probe `/var/tmp/sentinel/p731/a`): with `data class M(val r: Result<Map<String, Int>?>)`, `M(Result.success(null))` is the internal error
`cannot use rt.ResultSuccess[any](nil) (value of type *rt.Result[any]) as *rt.Result[map[string]int] value in argument to NewM`. `Result.success<Map<String, Int>?>(null)` compiles.

## Scope
- in: `Result.success(null)` (inferred `Result<Nothing?>`) as an argument, a result, an assignment; other covariant `Result` values if they share the cause
- out: —

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `Result.success(null)` (and any `Result.success(x)`) takes the type argument of the place its value goes to: new lowering `lower/ResultTypeArguments.kt`, before the inliners (argument, vararg element, result, variable, assignment, property, parameter default, branches of `if` / `when` / `try`, a `success` inside a `success`; the `null` of a `T?` of a generic declaration is `rt.Zero[T]()`). Golden `result_success_nullable`.
- Deviations from ticket/spec (+ ADR link): A `Result` that exists already (not the call) keeps its type: P-744.
- Findings / open questions added to docs/open-questions.md: P-744 (ticket)
- Verification: probes under /var/tmp/sentinel/p733 compared with JVM Kotlin (normal and --prod); the two new goldens and the related existing ones; :compiler:backend:test, :compiler:driver:test, :compiler:frontend-bridge:test, :stdlib:checkStdlib
