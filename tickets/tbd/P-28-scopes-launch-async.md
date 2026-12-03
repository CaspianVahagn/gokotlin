# P-28 · Structured concurrency: `coroutineScope`, `launch`, `async` / `await`, `supervisorScope`, exceptions across goroutines

| Field | Value |
|---|---|
| Stage / WP | S7.2-S7.3 (plan) |
| Depends on | P-27 |
| Route | scout |
| Spec | docs/adr/0029-coroutines-on-goroutines.md (sections 2, 3) |

## Goal
The structured builders on `rt.Scope` / `rt.Job` / `rt.Deferred[T]` with first-failure cancellation and exceptions rethrown in the parent.

## Scope
- in: `rt.Scope`, `Job`, `Deferred[T]`, `rt.CoroutineScope`, `SupervisorScope`, `Launch`, `Async`, `Await`, `Join`, `AwaitAll`, `JoinAll`; `CancellationException` (and `TimeoutCancellationException` class only) in the rt exception hierarchy (ADR-0006 pattern); non-Throwable panics converted as `catch` does; suppressed failures; supervisor failure printed as uncaught; stdlib declarations for all of these
- out: `delay` / timeouts (P-29), channels (P-30), `Dispatchers` constants may land here as ignored values (ADR-0029 section 5)

## Deliverables
- `rt/scope.go`, `rt/job.go`, `rt/cancellation.go` with table-driven tests under `go test -race`
- `stdlib/src/kotlinx/coroutines/*.kt`
- golden cases: `structured` (S7.2), `launch_async` (S7.3), `coroutine_exceptions` (child panic rethrown in parent with the child's stack, siblings cancelled, suppressed, `async` failure at `await`, supervisor), `cancellation_exception_catch`
- dialect.md: scopes, exceptions

## Acceptance criteria
- [ ] `coroutineScope` returns only after all children; the first failure is rethrown in the caller as the same object; sibling cancellation proven by a case that cannot finish otherwise
- [ ] a `CancellationException` of a cancelled child is not recorded as a failure (Q248)
- [ ] `rt` tests include a `-race` run of 100 repetitions of the scope tests
- [ ] golden `structured`, `launch_async`, `coroutine_exceptions` pass
- [ ] Open decisions of ADR-0029 that this ticket touches are answered by the owner (ADR status Accepted or amended)
- [ ] Definition of Done (CLAUDE.md) satisfied; coroutine golden cases carry the `.race` marker and are deterministic

## Notes
The Go spike of this research (a scope with `WithCancelCause`, `WaitGroup`, mutex-guarded first failure) passed `go test -race`; reuse its shape. No third-party errgroup.
