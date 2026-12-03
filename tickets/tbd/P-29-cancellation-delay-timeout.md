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
- [ ] a cancelled `delay` throws `CancellationException` within the test margin; timers are stopped (a test counts goroutines before/after)
- [ ] `withTimeout` throws `TimeoutCancellationException`; `withTimeoutOrNull` returns null; an outer scope is not cancelled by an inner timeout
- [ ] golden `cancellation`, `timeout_nested` pass with no ordering assertion between delays closer than 100 ms
- [ ] Open decisions of ADR-0029 that this ticket touches are answered by the owner (ADR status Accepted or amended)
- [ ] Definition of Done (CLAUDE.md) satisfied; coroutine golden cases carry the `.race` marker and are deterministic

## Notes
Go cannot interrupt a CPU loop: the documentation says so. `context.WithoutCancel` (Go 1.21+) for NonCancellable.
