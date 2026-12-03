# P-29 · Cancellation: `delay`, `yield`, `withTimeout` / `withTimeoutOrNull`, `isActive`, `ensureActive`, `NonCancellable`

| Field | Value |
|---|---|
| Stage / WP | S7.4 (plan) |
| Depends on | P-28 |
| Route | scout |
| Spec | docs/adr/0029-coroutines-on-goroutines.md (section 4) |

## Goal
Cooperative cancellation through `context.Context` with the Kotlin API.

## Scope
- in: `rt.Delay`, `Yield`, `WithTimeout`, `EnsureActive`, `IsActive`, `Job.cancel` / `cancelAndJoin`, `withContext(NonCancellable)`, `withContext(Dispatchers.X)` (ignored), timer cleanup; `currentCoroutineContext()` minimal
- out: ctx into Go library calls (P-34), channel and select cancellation (P-30, P-31)

## Deliverables
- `rt/delay.go`, tests with `-race`
- golden `cancellation` (S7.4: cancel a `delay`ing child and a polling loop, `withTimeout` that fires and one that does not, `finally` with `NonCancellable`), `timeout_nested`
- dialect.md: cancellation is cooperative, `catch (e: Exception)` catches it

## Acceptance criteria
- [x] a cancelled `delay` throws `CancellationException` within the test margin; timers are stopped (a test counts goroutines before/after)
- [x] `withTimeout` throws `TimeoutCancellationException`; `withTimeoutOrNull` returns null; an outer scope is not cancelled by an inner timeout
- [x] golden `cancellation`, `timeout_nested` pass with no ordering assertion between delays closer than 100 ms
- [x] Open decisions of ADR-0029 that this ticket touches are answered by the owner (ADR status Accepted or amended)
- [x] Definition of Done (CLAUDE.md) satisfied; coroutine golden cases carry the `.race` marker and are deterministic

## Notes
Go cannot interrupt a CPU loop: the documentation says so. `context.WithoutCancel` (Go 1.21+) for NonCancellable.

## Completion note
- Date: 2026-12-03
- Summary: `rt/delay.go`: `Delay` (timer + `select` on `ctx.Done()`, `Stop` on every way out; a goroutine-count test), `Yield`, `EnsureActive`, `IsActive` (context and `Scope`), `WithTimeout` / `WithTimeoutUnit` / `WithTimeoutPair` (the pair is what the inline stdlib `withTimeoutOrNull` uses), `WithContext` / `WithContextUnit` (`NonCancellable` runs the block under `context.WithoutCancel`, dispatchers are ignored), `CurrentContext`, the marker contexts `DispatchersDefault` / `IO` / `Unconfined` and `NonCancellable`. A `CoroutineContext` is the Go `context.Context` (TypeMapper); `NonCancellable` read as a value is `rt.NonCancellable` (ClassCodegen.objectValue). A timeout makes its `TimeoutCancellationException` in the frame of the `withTimeout` call and cancels its scope with it as the cause, so a nested outer deadline passes through the inner scope and an inner deadline never cancels the outer one. Stdlib: `delay`, `yield`, `withTimeout`, `withTimeoutOrNull`, `withContext`, `Dispatchers`, `NonCancellable`, `CoroutineContext`, `CoroutineDispatcher`, `coroutineContext`, `isActive`, `ensureActive`, `currentCoroutineContext`, and the `launch` / `async` overloads with a context. Goldens `cancellation` and `timeout_nested` (both `.race`).
- Deviations from ticket/spec (+ ADR link): `CoroutineContext` is `context.Context` and `NonCancellable` a marker context, not a `Job` (ADR-0029 amendment, Q265); `delay` takes `Long` only (Q263); `currentCoroutineContext()` is `rt.CurrentContext(ctx)` (Q264). No new ADR.
- Findings / open questions added to docs/open-questions.md: Q263, Q264, Q265.
- Verification (green): as P-28; `go test -race -count=100 -run 'Scope|Job|Deferred|Delay|Timeout' ./...` includes the delay and timeout tests; `cancellation` and `timeout_nested` run 5 times each, identical (their only delays are "a minute" ones that cancellation must cut short, or 50 ms against a minute; no two close deadlines are ordered).
- Review round: the six cases moved to `tests/golden/<case>/<case>.{kt,go,out,race}` (S8-04 layout, content byte-identical). IDE probe `-PideProbe :ide-golden-structured:compileKotlin` and `:ide-golden-cancellation:compileKotlin`: zero `e: file:` lines, only the expected JVM-backend `ClosedRange` failure. Re-run green: `./gradlew check :stdlib:checkStdlib :cli:test e2eTest` (241 golden, 5 e2e), `(cd rt && go test -race -count=100 -run 'Scope|Job|Deferred|Delay|Timeout' ./...)`.
