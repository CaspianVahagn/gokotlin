# P-463 · Readable Go: a close in `finally` of a value that the binding declares non-null is `defer x.Close()`

| Field | Value |
|---|---|
| Stage / WP | S9 (readable output, found in the 0.18.0-alpha gate 2026-12-23) |
| Depends on | P-451 |
| Route | scout |
| Spec | docs/dialect.md (P-291, a dropped error) |

## Goal
`val body = resp.body` with `try { ... } finally { try { body.close() } catch (_: Throwable) {} }` gives the same Go as `resp.body!!`.

## Scope
- in:
  - Today `defer func() { _ = body.Close() }()`; with `!!` it is `defer body.Close()`. The behaviour is the same. Since P-451 `resp.body` needs no `!!`, so users get the longer form.
  - `TryShapes.checkedInterface`: accept an initializer that is a checked read of a binding's non-null value (`rt.NonNil`), not one of the trusted built-in results (P-320, no check).
  - Remove the `!!` and its `@Suppress` in `stdlib/ext/httptest/Httptest.kt` (`bodyText`).
- out: —

## Acceptance criteria
- [ ] Golden for `resp.body` and a trusted result (`net.pipe()`); `httptest_dsl` unchanged.
- [ ] Definition of Done (CLAUDE.md) satisfied.
