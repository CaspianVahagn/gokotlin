# P-322 · Cast a Go interface value to a bound Go class (`token.claims as MapClaims`)

| Field | Value |
|---|---|
| Stage / WP | post-POC (found in P-316, Q787) |
| Depends on | P-316 |
| Route | major (type operator codegen) |
| Spec | S3-08 (type checks and casts), docs/dialect.md#calling-go-s5-07 |

## Goal
`token.claims as MapClaims` / `is MapClaims` / `as? MapClaims` on a value that Go hands out as an interface compile to a Go type assertion (`token.Claims.(jwt.MapClaims)`).

## Problem
Reading jwt claims is usually `token.Claims.(jwt.MapClaims)`. Casting a Go interface value to a bound Go class is reported unsupported today (existing S3-08 behaviour). gokt-realword avoids it by passing its own claims class.

## Scope
- in: `is` / `as` / `as?` / `when (x) { is T -> }` from a Go interface stub type (or `Any?` holding a Go value) to a bound Go struct pointer type, a defined map/slice type and another Go interface; failure of `as` throws `ClassCastException`.
- out: generic Go types.

## Acceptance criteria
- [ ] golden with stdlib types (e.g. `error` → `*fs.PathError`, `fs.FS` → `fstest.MapFS`) and an e2e with the jwt-shaped module of `tests/e2e/go_map_claims`
- [ ] Definition of Done (CLAUDE.md) satisfied
