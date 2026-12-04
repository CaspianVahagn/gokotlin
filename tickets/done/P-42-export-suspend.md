# P-42 · Export 6: `suspend` functions seen from Go

| Field | Value |
|---|---|
| Stage / WP | S6.6 (plan) |
| Depends on | P-37, P-39 (if decision #6 maps cancellation to `ctx.Err()`), ADR-0030 decision #6 (owner) |
| Route | scout |
| Spec | docs/adr/0030-export-to-go.md (section 7), ADR-0029 (section 1, 4), plan S6.6 |

## Goal
A Go caller invokes `suspend fun` as `F(ctx, ...)` with its own context, cancellation and deadlines work through the export, and Go can implement `suspend` interface methods.

## Open decisions
| # | Question | Options | Assumed (recommendation) |
|---|---|---|---|
| 6 | Cancellation at the export boundary | A `ctx.Err()` in the `@Throws` wrapper; B the `CancellationException` itself; C `suspend` requires `@Throws` | A |

## Scope
- in: tests and fixes: `Fetch(ctx, n)` with `context.Background()`, `WithTimeout`, `WithCancel` mid-call (a `delay` inside returns promptly; the panic or the error is the agreed one); `suspend` interface method implemented by a Go type (`Fetch(ctx, n)`), and a Kotlin suspend function value parameter written in Go as `func(ctx context.Context, x int) int`; `suspend` extension / member of a final class; `@Throws suspend` wrapper per decision #6; `go test -race` on the interop case; scope builders are not part of the export (a `CoroutineScope` receiver in a public signature is a diagnostic or `*rt.Scope`: decide in the ticket, default diagnostic).
- out: `Flow` / `Channel` in signatures (Go `chan` forms exist, tested by P-40's table only if trivial).

## Deliverables
- `tests/interop/export_suspend/` (Kotlin library + Go test under `-race`), `tests/golden/export_suspend` (`.go` shape).
- `docs/dialect.md` "Export to Go": suspend; mention that the consumer must pass a live `ctx`.

## Acceptance criteria
- [x] Cancelling the context during `Fetch` unwinds the Kotlin coroutine; the Go caller sees the error / panic of decision #6 and `errors.Is(err, context.Canceled)` holds for option A.
- [x] A Go implementation of a `suspend` interface method is called from Kotlin with the caller's context.
- [x] `go test -race ./...` clean in the case.
- [x] Definition of Done (CLAUDE.md) satisfied.

## Notes
`suspend` export already compiles to `func Fetch(ctx context.Context, n int) int` (spike).

<!-- On completion: append the Completion note (see TEMPLATE), git mv to tickets/done/, tick it in tickets/README.md -->

## Completion note
- Date: 2026-12-04
- Summary: a `suspend` function was `F(ctx, ...)` already; this ticket adds the `@Throws suspend` wrapper and the tests. Decision #6 A: the wrapper of a `@Throws suspend` function (top-level, extension, method of a final class) is `func Fetch(ctx context.Context, n int) (int, error) { return rt.TryCtx(ctx, func() int { return fetch(ctx, n) }) }`; new `rt.TryCtx` / `rt.TryCtxErr` (`rt/gocall.go`) return `ctx.Err()` (`context.Canceled` / `context.DeadlineExceeded`, so `errors.Is` holds and `err == ctx.Err()`) for a `CancellationException` while `ctx` is done, every other exception as the error (as `rt.Try`). The diagnostic `@Throws on a suspend function` is gone (`GoNames.throwsProblem`). Kotlin code of another package calls the wrapper through `rt.MustCtx(ctx, func() (int, error) { return core.Fetch(ctx, n) })` / `rt.CheckCtx`, which throw `ctx.Err()` as the `CancellationException` of `ctx` again (so `catch (e: CancellationException)` works and the calling coroutine ends as cancelled); the closure is needed because Go cannot pass `ctx` and the two results of a call to one function. `GoThrows.wrapperBody` / `rethrow` take the suspend variant; `IrToGo.throwsWrapper`, `throwsCall` and `ClassCodegen` pass it. `suspend` without `@Throws` panics as before.
- Tests: `tests/interop/export_suspend` (Kotlin `core` + `api`, Go test under `-race`: `Fetch` with `Background`, error result, cancel mid-call (`SlowFetch` returns promptly, `errors.Is(err, context.Canceled)`, `err == ctx.Err()`), `WithTimeout` (`DeadlineExceeded`), a ctx already done, a `withTimeout` of the function's own (exception itself, not `ctx.Err()`), unannotated panics with `CancellationException`, extension `String_shout`, method `Counter.Add`, a Go type implementing the `suspend` interface method `Source.Fetch(ctx, n)` and seeing the caller's context value and its deadline, a `func(ctx context.Context, x int) int` as `suspend (Int) -> Int`, another Kotlin package calling the wrappers, a `CoroutineScope` receiver as `*rt.Scope` inside `rt.CoroutineScopeUnit`); `tests/golden/export_suspend` (`.go` shape, `.out`, `.race`); `rt/gocall_test.go` table `TestTryCtxMapsCancellation`, `TestMustCtxThrowsCancellationAgain`; `export_throws_unsupported` now uses a generic suspend function for its former suspend case.
- Deviations: a `CoroutineScope` in a public signature is `*rt.Scope`, not a diagnostic (the ticket allowed either; it already compiled, a Go caller can only obtain a scope inside `rt.CoroutineScope` / `rt.RunBlocking`, and a diagnostic would be a new check): Q415. `api.txt` of `tests/interop/export_api` and `consumer/lib` unchanged (no suspend declaration in them), `api-check` / `export --check` pass in `interopTest`.
- Open questions: Q415 (scope as `*rt.Scope`), Q416 (a CancellationException of a live ctx stays the exception, no `DeadlineExceeded`), Q417 (`MustCtx` closure); Q407 reworded (`@Throws` on `suspend` works, generic and `inline` still do not).
- Docs: `docs/dialect.md` "Export to Go: `suspend` functions seen from Go" (consumer must pass a live `ctx`, the error mapping, `*rt.Scope`).
- Verification (2026-12-04): `./gradlew build check e2eTest` BUILD SUCCESSFUL (goldenTest incl. `export_suspend` and `export_throws_unsupported`, interopTest 9 passed incl. `export_suspend` with determinism check and api-check, launcherCheck, e2eTest 8 passed); `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)` clean.
