# P-34 · `context.Context` into Go library calls from suspend functions

| Field | Value |
|---|---|
| Stage / WP | S7.4 (plan) |
| Depends on | P-29, P-19 |
| Route | scout |
| Spec | docs/adr/0029-coroutines-on-goroutines.md (section 4, Open decision 4) |

## Goal
A suspend function can pass its coroutine context to Go functions that take `context.Context`, so that blocking Go calls (HTTP, DB) are cancelled with the coroutine.

## Scope
- in: how bind stubs show `context.Context` today (check ADR-0009 / ADR-0025; Q250 asks), `goContext()` / `currentCoroutineContext().asGo()` usable as the Go argument, golden with `net/http` request (httptest server) cancelled by `withTimeout`
- in (only if the owner chooses option 4(b)): gokt-bind emits first-parameter-`context.Context` functions as `suspend` with automatic ctx behind a `gokt.yaml` flag
- out: the S6.6 export of suspend functions (P-01)

## Deliverables
- stdlib edit, possibly `bind/` change, golden `ctx_http`, dialect.md

## Acceptance criteria
- [x] a blocked HTTP call is cancelled by the surrounding `withTimeout`, the Go error becomes the `CancellationException` / `GoError` documented in the ticket
- [x] without opt-in nothing changes for existing programs
- [x] Open decisions of ADR-0029 that this ticket touches are answered by the owner (ADR status Accepted or amended)
- [x] Definition of Done (CLAUDE.md) satisfied; coroutine golden cases carry the `.race` marker and are deterministic

## Notes
Depends on the owner's answer to Open decision 4.

## Completion note
- Date: 2026-12-03
- Summary: Q250 answered: the stub shows `context.Context` as the `external interface go.context.Context` (parameters `Context?`), no bind change needed (Q277). `goContext()` (suspend) and `CoroutineContext.asGo()` in `stdlib/src/kotlinx/coroutines/Coroutines.kt` are generic in their result (the type is taken from where the value goes) and compile to the bare `ctx`; `IntrinsicSpec` treats the target `ctx` as a value, not a function name. `rt.Scope.bodyPanicked` counts a `GoError` that wraps `context.Canceled`, `context.DeadlineExceeded` or a `CancellationException` (net/http returns the context's cause) as a cancellation **while the coroutine's context is cancelled** (`cancelledGoCall`, `rt/gocancel_test.go`), so a cancelled `launch` does not fail its scope and `withTimeout` throws its `TimeoutCancellationException`. Golden `ctx_http`: an `httptest` server whose handler blocks until the request context is done; `newRequestWithContext(goContext(), …)`; `withTimeout`, `withTimeoutOrNull` and `cancelAndJoin` interrupt the request, the server reports that the client went away; the GoError caught inside is shown (its text names the timeout, not printed whole because it holds the port).
- Deviations from ticket/spec (+ ADR link): option 4(b) is not built (owner decision 4a); the Go error becomes a `GoError` inside the coroutine and a cancellation outside it, which is documented in dialect.md; `rt.Scope.bodyPanicked` is touched (ADR-0029 amendment P-34, Q278); a result type that is generic and unchecked (Q276).
- Findings / open questions added to docs/open-questions.md: Q276, Q277, Q278 (Q250 marked answered).
- Docs: `docs/dialect.md` section "Coroutines: the context in Go library calls (P-34)"; ADR-0029 amendment; `Intrinsics.kt` kdoc for `ctx`.
- Verification: `goldenTest -Pcase=ctx_http --rerun-tasks` 5 times PASS (no timing in the output; the handler ends when the client goes away, `release` is a safety net); full gate BUILD SUCCESSFUL; `-PideProbe :ide-golden-ctx_http:compileKotlin` after `ideStubs`: no `e: file:` line; `bind/` untouched.
