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
- [x] `coroutineScope` returns only after all children; the first failure is rethrown in the caller as the same object; sibling cancellation proven by a case that cannot finish otherwise
- [x] a `CancellationException` of a cancelled child is not recorded as a failure (Q248)
- [x] `rt` tests include a `-race` run of 100 repetitions of the scope tests
- [x] golden `structured`, `launch_async`, `coroutine_exceptions` pass
- [x] Open decisions of ADR-0029 that this ticket touches are answered by the owner (ADR status Accepted or amended)
- [x] Definition of Done (CLAUDE.md) satisfied; coroutine golden cases carry the `.race` marker and are deterministic

## Notes
The Go spike of this research (a scope with `WithCancelCause`, `WaitGroup`, mutex-guarded first failure) passed `go test -race`; reuse its shape. No third-party errgroup.

## Completion note
- Date: 2026-12-03
- Summary: the structured builders on `rt`. `rt/scope.go`: `Scope` is the node of every coroutine, `coroutineScope`, `supervisorScope` and `runBlocking` (context from `context.WithCancelCause`, a `WaitGroup` of the children, the first failure under a mutex, later failures in the first one's `suppressed`); `CoroutineScope` / `SupervisorScope` / `RunBlocking` (and `...Unit` twins) wait for the children and rethrow the first failure, the same object, in the caller's goroutine; the first failure of a child is passed to the launching scope when it happens, not when the child ends; a `CancellationException` is never a failure (Q248); a Go panic of a child is converted as `catch` does (`ToThrowable`); a supervisor prints a failing `launch` as an uncaught exception. `rt/job.go`: `Job` (a Go interface, so a `*Deferred[T]` is a Job), `Scope.Launch`, `Async` / `AsyncUnit`, `Await`, `Join`, `Cancel`, `CancelAndJoin`, `IsActive` / `IsCompleted` / `IsCancelled`, `AwaitAll`, `JoinAll` and the collection forms. `rt/cancellation.go`: `CancellationException` (an `IllegalStateException`) and `TimeoutCancellationException` classes (ADR-0006 pattern), `ThrowIfCancelled`, `AwaitCancellation`. Stdlib `kotlinx.coroutines` (`Coroutines.kt`): `coroutineScope`, `supervisorScope`, `launch`, `async`, `Job`, `Deferred`, `awaitAll`, `joinAll`, `awaitCancellation`, the two exception classes; TypeMapper maps `Job` to `rt.Job`, `Deferred<T>` to `*rt.Deferred[T]`, and `exceptionName` knows the two `kotlinx.coroutines` exceptions (user subclasses embed `rt.CancellationExceptionBase`). Golden `structured`, `launch_async`, `coroutine_exceptions`, `cancellation_exception_catch` (all `.race`).
- Deviations from ticket/spec (+ ADR link): `Job` is an interface and not `*rt.Job`, `launch` a method of `*rt.Scope` (ADR-0029 amendment); `awaitCancellation()` added (the cases need a child that only cancellation can end); a coroutine launched into an already cancelled scope never starts (Q260); `await`/`join` of the coroutine whose failure cancelled the caller wait for it (Q262). No new ADR.
- Findings / open questions added to docs/open-questions.md: Q257 (`Nothing` as a block result), Q258 (try as value with a Unit branch, pre-existing), Q259 (`joinAll` of a list of `Deferred`), Q260, Q261 (`kotlin.coroutines.cancellation` alias), Q262.
- Verification (green): `./gradlew check :stdlib:checkStdlib :cli:test e2eTest`; `(cd rt && gofmt -l . && go vet ./... && go test -race ./... && go test -race -count=100 -run 'Scope|Job|Deferred|Delay|Timeout' ./...)`; each new golden case run 5 times with `goldenTest -Pcase=<name> --rerun`, plus 300 runs of the `coroutine_exceptions` binary under `-race`, identical every time (a first version of the suppressed case was timing dependent, a sibling that had not started was never run; it now synchronises through a channel).
- Review round: the six cases moved to `tests/golden/<case>/<case>.{kt,go,out,race}` (S8-04 layout, content byte-identical). IDE probe `-PideProbe :ide-golden-structured:compileKotlin` and `:ide-golden-cancellation:compileKotlin`: zero `e: file:` lines, only the expected JVM-backend `ClosedRange` failure. Re-run green: `./gradlew check :stdlib:checkStdlib :cli:test e2eTest` (241 golden, 5 e2e), `(cd rt && go test -race -count=100 -run 'Scope|Job|Deferred|Delay|Timeout' ./...)`.
