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
- [ ] Golden with the output of JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied
