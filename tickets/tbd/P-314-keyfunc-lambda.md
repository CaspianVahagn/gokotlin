# P-314 · Named Go func types with a `(T, error)` result from a Kotlin lambda (`jwt.Keyfunc`) (RW-02)

| Field | Value |
|---|---|
| Stage / WP | post-POC (gokt-realword finding RW-02, from P-313) |
| Depends on | — |
| Route | major (stubgen + codegen of func-type conversions) |
| Spec | ADR-0038 (amendment P-287: lambdas as Go func types with an `error` result), ADR-0048, docs/dialect.md#calling-go-s5-07 |

## Goal
A Kotlin lambda can be passed where Go wants a named func type whose results are `(T, error)`, so `jwt.Parse` / `parseWithClaims` are callable and nobody writes JWT verification by hand.

## Problem
```kotlin
parseWithClaims(token, claims, Keyfunc { t -> secret })
// error: Too many arguments for 'constructor(): Keyfunc'.   error: Cannot infer type for value parameter 't'.
```
The stub is `class Keyfunc { operator fun invoke(p0: Token?): Any? }`: callable, not writable. P-287 made a named func type with a single `error` result an alias of its Kotlin function type (the lambda may throw a `GoError`, which becomes Go's `err` through `rt.Caught`). `(T, error)` was left out.

Security note: the workaround in gokt-realword (`auth/Jwt.kt`: `parseUnverified` + `method.verify` + `newValidator().validate`) once verified over golang-jwt's re-encoded `signingString()`, so a modified payload kept its signature.

## Scope
- in: named func types whose last result is `error` and that have exactly one other result (`func(...) (T, error)`): alias of `(...) -> T` in the stub; lambda → Go func literal that returns `(v, nil)` or `(zero, err)` from a thrown exception (same rule as P-287: `GoError` → its `err`, other `Throwable` → wrapped); Go value of such a type back into Kotlin and back to Go (P-304 regression shape) still works; nullability of `T` per ADR-0048.
- in: trailing-lambda form `parseWithClaims(token, claims) { t -> key }`.
- out: multiple non-error results (`(A, B, error)`): diagnostic naming the limitation, or Q-row.
- out: RW-01 (`MapClaims`, P-316), RW-03 (nil results of interface implementations, P-315).

## Deliverables
- stubgen / binding change for the alias; codegen for the conversion (look at how P-287 does `fn:` for a single `error` result)
- golden case(s), e.g. `func_type_value_error` (lambda returning value, lambda throwing GoError, lambda throwing a Kotlin exception, value round trip)
- an interop test against golang-jwt if `tests/interop` already pins third-party modules; otherwise a local Go package in the golden/interop fixture with `type Keyfunc func(*Token) (any, error)` and `func Parse(s string, kf Keyfunc) (*Token, error)`
- ADR-0038 amendment section (P-314), docs/dialect.md, docs site `interop/calling-go.mdx` (+ `reference/agents.mdx` row)

## Acceptance criteria
- [ ] `parseWithClaims(token, claims) { t -> key }` compiles and runs against a Go `Keyfunc`-shaped type; a thrown `GoError` comes out as Go's `err`, the value as `T`
- [ ] the existing P-287 / P-304 goldens unchanged
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- After this lands, gokt-realword `auth/Jwt.kt` `parseToken` is rewritten to use `parseWithClaims` (done by the sentinel in the P-313 follow-up).
