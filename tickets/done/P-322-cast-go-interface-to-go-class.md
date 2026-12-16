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
- [x] golden with stdlib types (e.g. `error` → `*fs.PathError`, `fs.FS` → `fstest.MapFS`) and an e2e with the jwt-shaped module of `tests/e2e/go_map_claims`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note (2026-12-16)
- Targets (`IrToGo.operatorTarget`, new `goTypeTarget`): besides a Go struct (P-105's `structTarget`, unchanged: `rt.IsStruct` / `rt.AsStruct` / `rt.AsStructOrNil`, value or pointer in the interface), a non-generic Go interface (`fs.ReadFileFS`, `io.Reader`) and a named non-struct Go type (`@GoName(recv = "value")`: `jwt.MapClaims`, `fstest.MapFS`, `scanner.ErrorList`, `time.Duration`) are targets of `is` / `!is` / `as` / `as?` / `as T?` / `is T?` / smart casts / `when` branches, through the same rt calls as a class of the program: `rt.Is[jwt.MapClaims](x)`, `rt.As[...](x, "fq name")` (Kotlin's `ClassCastException` / `NullPointerException`), the comma-ok `x.(T)` narrowing of `if (x is T)` and type switches. `x as? MapClaims` / `x as MapClaims?` box the value like a value class of the program (`rt.AsPtrOrNil[jwt.MapClaims]`, `rt.AsPtrOrNilCast`, P-226's path); `x is PathError?` / `x as PathError?` of a struct are the new `rt.IsStructOrNil` / `rt.AsStructOrNilCast` (they were `rt.IsOrNil[*fs.PathError]`, which missed a struct held by value).
- `TypeMapper.boxedElem`: a nullable Go named type (`MapFS?`, `Duration?`) is the box `*T` (it had no Go type, so the result of `as?` could not exist): the type that a stub already writes `T?` for (a Go `*time.Duration`, `rt.Lookup`'s `*V`). New `TypeMapper.isGoValueClass`. All box machinery applies (`?.`, `?:`, `!!` = `rt.Deref`, `rt.AnyOrNil` into `Any?`, `rt.BoxValue` into a Go interface; golden `boxed` / `forced`).
- Frontend (ADR-0001 amendment P-322): Kotlin's web rules `CANNOT_CHECK_FOR_EXTERNAL_INTERFACE` (an error for `x is Reader`) and `UNCHECKED_CAST_TO_EXTERNAL_INTERFACE` (warning) are JS's; `Session` now reports into `ExternalInterfaceChecks`, a collector that drops them when reported. Dropping them after the fact is not enough: with the error in the collector fir2ir leaves unbound fake-override symbols on calls of inherited members (291 for one `x is Reader`, a `should not be called` crash in the first lowering).
- `GoError` (deviation from "cast the Go error" being implicit, as the brief allowed): a `GoError` is the Kotlin exception around the Go error, so `e is PathError` / `e as PathError` / `e as? ReadFileFS` of a `GoError` (also a `when` subject) are reported with the hint `e.err is PathError`; any Kotlin exception to a Go struct or named type is reported too (never succeeds); a Kotlin exception to a Go interface stays a test (a Kotlin class may implement one). The Kotlin frontend already calls these casts "can never succeed" / "always false". A generic Go type target (`is Pointer<*>`) is reported with its own message (Kotlin erases the type arguments); the S3-08 message now names Go interfaces / classes (golden `casts_unsupported.err` updated).
- Goldens: `go_iface_to_go_class_cast` (new: `error` -> `*fs.PathError` via `e.err` with `is` narrowing, `as`, `as?`, `as T?`; `fs.FS` -> `fstest.MapFS` with `as`, `as?`, `is`, `!is`, smart cast to the map and its Go method, `!is` + return, a `when` on the interface; `fs.FS` -> `fs.ReadFileFS` / `fs.StatFS`, `io.Reader` -> `io.WriterTo`; `error` -> `scanner.ErrorList`; `any` -> `time.Duration`; a type parameter operand; a `when` with six Go-class branches and `null`; the caught `ClassCastException` / `NullPointerException` and an uncaught CCE in `.panic`), `go_iface_to_go_class_cast_unsupported` (new: the GoError / exception / generic diagnostics). e2e `go_map_claims` extended: `token.claims as MapClaims` (a write through it is seen in the map), `as?`, `is`, a narrowing `if`, a Kotlin class implementing `Claims` (`as?` null, `as` CCE), a token without claims (NPE), a `when` over `Claims?`.
- rt: `IsStructOrNil`, `AsStructOrNilCast` (rt/iface.go) with the table test `TestStructOrNil`.
- Findings: Q840 (pre-existing: `println` of a null Go struct pointer prints `<nil>`), Q841 (a `GoError` caught as `Exception` is tested as the exception for a Go interface target; documented).
- Verification: `goldenTest -Pcase=go_iface_to_go_class_cast` / `go_iface_to_go_class_cast_unsupported` / `casts_unsupported` PASS (twice, byte-identical `.go`); full `goldenTest` 591 passed, 0 failed, no existing `.go` changed; `e2eTest -Pcase=go_map_claims` PASS; `:compiler:backend:test`, `:compiler:frontend-bridge:test`, `:compiler:driver:test --tests gokotlin.driver.NestedClassesLeakTest` pass; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` clean / ok; `launcherSync` leaves `gokt/` unchanged.
- Docs: `docs/dialect.md` (Casts: *Casts to a Go class*; Calling Go: *Interface values to Go classes*), CHANGELOG Unreleased / New, Q787 moved to `docs/close_questions.md`, ADR-0001 amendment. Docs-site pages not edited here (per the brief): `guide/interop`-side pages on calling Go and errors, the casts / type-test pages, `reference/agents.mdx`, `decisions/casts.mdx`.

## Review fix (2026-12-17)
- Regression found by the sentinel's gate: e2e `go_func_options` failed with "the value `three` ... is passed to the pointer parameter 'h' of the Go example.com/opts.Twice". `opts.Hook` (`type Hook func(*state) error`) is a class (P-304) whose stub writes `Hook?` for the Go value `Hook` (nil is null, P-154); the box of `TypeMapper.boxedElem` made `Hook?` a `*opts.Hook`, so P-107's check of pointer parameters (`TypeMapper.isBoxed`) fired. Fix: `GoStub.isFuncType` (a value class with the call operator `invoke`, `@GoName(recv = "call")`); `TypeMapper.isGoValueClass` excludes it, so `Hook?` is unmapped as before P-322 and a defined func type is no target of `goTypeTarget` (reported as before).
- Defined map and slice types keep the box (decision): the stubs write `MapClaims?` only for a Go pointer `*jwt.MapClaims` (`StubTypes.named` adds `?` only for interfaces and func types), so the nil form would give one Kotlin type two Go types and break P-107's pointer parameters; and a nil Go map is a non-null empty map in Kotlin (P-340), which the nil form would read as null.
- e2e `go_func_options` pins it: `twiceOf(three) + twice(add(1))` with `fun twiceOf(h: Hook) = twice(h)` (a `val` and a parameter, `opts.Twice(h)` by value).
- Verification: `e2eTest -Pcase=go_func_options` PASS, full `e2eTest`, `goldenTest -Pcase=go_iface_to_go_class_cast` PASS, full `goldenTest`, `:compiler:backend:test` pass (results in the major report).

