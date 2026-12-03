# P-02 · Coroutines and concurrency (S7)

| Field | Value |
|---|---|
| Stage / WP | S7 (plan) |
| Depends on | R-01 |
| Route | umbrella (research done 2026-12-03, ADR-0029 accepted 2026-12-03) |
| Spec | docs/adr/0029-coroutines-on-goroutines.md, docs/open-questions.md (Q153 Q154) |

## Goal
Coroutines and `suspend` on goroutines and channels (D18), including `select` with non-local jumps and channel variance.

## Scope (umbrella)
P-02 stays open until every sub-ticket is done. Design: ADR-0029 (`suspend` = implicit `ctx context.Context` first parameter, `kotlinx.coroutines` names in our stdlib, `rt.Scope` / `Job` / `Deferred[T]`, `Channel<T>` over `chan T`, inline `select`, function-based `Flow`). The owner answers the "Open decisions" table of the ADR before P-27 starts; P-31 needs none and may start at once.

| Sub-ticket | Title | Depends on | Route |
|---|---|---|---|
| P-31 | Inline `select` with non-local jumps (Q153) | S5-06 | scout |
| P-27 | `suspend` as `func(ctx, …)`, suspend lambdas, `runBlocking`, `suspend fun main` | ADR-0029 accepted | scout |
| P-28 | `coroutineScope`, `launch`, `async`, `supervisorScope`, exceptions across goroutines | P-27 | scout |
| P-29 | `delay`, `withTimeout`, `isActive`, `ensureActive`, `NonCancellable` | P-28 | scout |
| P-30 | `Channel<T>`, `produce`, Q154 variance | P-28, P-31 | scout |
| P-32 | `Mutex`, `withLock` | P-28 | drone |
| P-33 | Minimal cold `Flow` | P-28 | scout |
| P-34 | `context.Context` into Go library calls | P-29, P-19 | scout |
| P-35 | `-race` gate, traces, debugger frames, e2e fan-out, docs | P-29, P-30, P-32, P-33 | scout |

## Out of the umbrella
Export of suspend functions to Go (P-01 / S6.6), virtual-time test scheduler, `StateFlow` / `SharedFlow`, dispatchers beyond "ignored".

## Completion
When all sub-tickets are in `tickets/done/`: append the Completion note here, move this file, tick the index row.

## Completion note
- Date: 2026-12-03
- Summary: S7 is done: coroutines are goroutines with structured scopes ([ADR-0029](../../docs/adr/0029-coroutines-on-goroutines.md)). P-31 inline `select` with non-local jumps (Q153); P-27 `suspend` as `func(ctx, …)`, suspend lambdas, `runBlocking`, `suspend fun main`; P-28 `rt.Scope` / `Job` / `Deferred`, `coroutineScope`, `launch`, `async`, `supervisorScope`, exceptions across goroutines; P-29 `delay`, `yield`, `withTimeout(OrNull)`, `isActive`, `ensureActive`, `NonCancellable`; P-30 `Channel<T>` over `chan T`, `produce`, invariant (Q154); P-32 `Mutex`, `withLock`; P-33 cold `Flow`; P-34 `goContext()` into Go calls; P-36 codegen papercuts (trailing `return`, `Nothing` results, Unit branch as a value: Q255 Q257 Q258); P-35 `-race` gate, trace golden, debugger `ctx` / step glue, e2e `coroutine_fanout`, docs. All decisions of the ADR were taken by the owner (recommendations) and the heading is now "Decisions".
- Deviations from ticket/spec (+ ADR link): see the amendments of ADR-0029 (P-27 to P-36); out of the umbrella as planned: export of suspend functions (P-01), virtual time, `StateFlow` / `SharedFlow`, real dispatchers.
- Findings / open questions added to docs/open-questions.md: Q247 to Q281 (coroutines).
- Verification: see the notes of P-27 to P-36; last full gate `./gradlew check :stdlib:checkStdlib :cli:test e2eTest` BUILD SUCCESSFUL, `rt` `go test -race ./...` ok, plugin tests and `buildPlugin` ok.
