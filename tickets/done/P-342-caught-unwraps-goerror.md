# P-342 · A thrown `GoError` in a Kotlin lambda that Go calls as `func(...) error` is the Go error it wraps (`rt.Caught`, Q796)

| Field | Value |
|---|---|
| Stage / WP | post-POC (Q796, found in P-329) |
| Depends on | P-329 |
| Route | major (small; rt + codegen-visible behaviour, same files as P-341) |
| Spec | docs/dialect.md P-287 paragraph, ADR-0038 (P-329 amendment) |

## Goal
One rule wherever Go calls Kotlin: a thrown `GoError` reaches Go as the Go error it wraps, so `throw skipDir!!` in an `fs.WalkDir` lambda skips the directory as in Go.

## Scope
- in: `rt.Caught` (P-287 single-`error` lambdas) unwraps a thrown `GoError` like `rt.CaughtValue` (P-314) and `rt.TryImpl*` (P-329) already do; rt tests; golden; dialect.md P-287 paragraph (drop the "`return skipDir`" workaround note or keep it as an alternative); Q796 closed.
- out: Q797 (`GoError` into a Go `any`).

## Acceptance criteria
- [x] golden (new or extended P-287 case): `fs.WalkDir` over an `fstest.MapFS` with `throw skipDir!!` skips the directory; output shows the skipped entries are absent and the walk returns no error.
- [x] `rt` table-driven test for `Caught` with a GoError, a plain Kotlin exception and a Go runtime error.
- [x] Owner decision 2026-12-16 (Q796: unwrap) recorded; Q796 moved to `docs/close_questions.md`.
- [x] Definition of Done (CLAUDE.md) satisfied, docs site page `interop/go-interfaces.mdx` / `interop/calling-go.mdx` where P-287 lambdas are described.

## Notes
`rt/gocall.go`: `Caught`, `catchValue`, `unwrapGoError`.

## Completion note (2026-12-16)
- Summary: `rt.Caught` (deferred by every Kotlin lambda that Go calls as a function with a single `error` result, P-287: the literal written at the place and the wrapper around a function value) now runs `catchValue` and then `unwrapGoError`, the rule of `rt.CaughtValue` (P-314) and `rt.TryImpl*` (P-329): a thrown `GoError` is the Go error that it wraps, so `throw skipDir!!` in an `fs.WalkDir` lambda is `fs.SkipDir` itself and skips the directory; a `GoError` around a `%w` error is that error (`errors.Is` as before); any other Throwable stays itself, a Go runtime error is the Kotlin exception of its kind, a foreign panic goes on. One rule now wherever Go calls Kotlin through a Go signature with an `error` result; only `rt.Try*` / `TryCtx*` (the `@Throws` wrappers) keep the exception itself. No generated Go changes (the call sites already defer `rt.Caught`).
- Owner decision 2026-12-16 (Q796: unwrap) recorded in the ADR-0038 amendment P-342 and the closed Q796 row (docs/close_questions.md).
- Deviations: none. docs/dialect.md: the P-287 paragraph (the "`return skipDir`, do not throw it" note replaced by the new rule; returning stays the plain form) and the P-329 bullet of *Kotlin classes that implement Go interfaces* (the exception for P-287 lambdas removed).
- Findings: none new. The Q796 row was moved to docs/close_questions.md rebuilt from the committed text plus a resolved Disposition (the Disposition the sentinel had written in the tree copy was lost by a failed edit script; its content, the owner decision, is in the new Disposition).
- Verification: `goldenTest -Pcase=go_func_type_error_result` PASS (extended: `thrownSkip`, `throw skipDir!!` over an `fstest.MapFS` skips `a` and its entries, the walk returns no error, also through `walkDirResult`; `thrownError`, a thrown `GoError` of `fs.ErrPermission` ends the walk and the caller's `GoError` is equal to it, `errors.Is` holds; fails at run time with the old `rt.Caught`); `(cd rt && gofmt -l . && go vet ./... && go test ./...)` ok (`TestCaughtTurnsTheThrownExceptionIntoTheResult` with the rows "throws a GoError: its Go error" and "throws a GoError of a wrapped error: that error", next to a plain Kotlin exception and a nil dereference; new `TestCaughtSkipDirSkipsTheDirectory`); `launcherSync` + `launcherCheck` OK (gokt/ unchanged by P-342; `gokt/tui/Fields.go` defers `rt.Caught` in a validator that returns errors, does not throw GoErrors). Docs site: text handed to the sentinel. Full gate: by the sentinel.
