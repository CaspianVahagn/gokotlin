# P-99 · Go-native concurrency DSL `gokotlin.concurrent`: `group(ctx) { go { } }`, context, `select` on `ctx.Done()` and timers, locks; coroutines become the Kotlin escape hatch

| Field | Value |
|---|---|
| Stage / WP | post-POC (owner request 2026-12-06) |
| Depends on | — (S5-05 `go`/`defer`/`WaitGroup`, S5-06 `Chan`/`select`, P-31 `select` jumps, P-98 / ADR-0038 `stdlib/ext` mechanism, S5-04 stubs: all done) |
| Route | research -> scout |
| Spec | docs/dialect.md#interop-intrinsics-s5-05, #channels-and-select-s5-06, #coroutines-overview-s7-adr-0029; ADR-0029, ADR-0038; new ADR-0039 (below) |

## Goal
Make Go's own concurrency model (goroutines, channels, `select`, `context.Context`) the primary, first-class way to write concurrent gokotlin, with a small all-inline DSL whose generated Go is what a Go developer writes by hand. Kotlin coroutines (ADR-0029) stay unchanged as the escape hatch for Kotlin developers and ported kotlinx code.

## Why
Goroutines and channels are part of the Go language and runtime; Kotlin coroutines are a library on top of Kotlin. Today the raw primitives exist (`go { }`, `Chan<T>`, `select`, `defer`, `WaitGroup`), but anything with cancellation, error propagation or timeouts pushes users into `runBlocking` / `suspend`, which hides the `ctx` that every Go library expects, and the docs present coroutines as the concurrency story.

## Scope
- in:
  - ADR-0039 "Go-native concurrency DSL" (research step, owner accepts before the scout starts)
  - `stdlib/ext/concurrent/` (ADR-0038 mechanism), package `gokotlin.concurrent`, added on import, all `inline` / `@GoIntrinsic`, no new `rt` types unless the ADR shows one is needed
  - docs: `docs/dialect.md` new section "Concurrency (Go-native)" ahead of the coroutine sections; the coroutine overview points to it; docs site (`../gokotlinDocs`) gets a `guide/concurrency` page (Go-native) and `guide/coroutines` is re-framed as the Kotlin track; a `decisions/` page or section "why goroutines first, coroutines as escape hatch"
  - golden cases + one e2e app (fan-out with timeout, run under `-race`)
- out: changes to coroutines / `kotlinx.coroutines` API (ADR-0029 stays); `golang.org/x/sync` dependency; pipeline/stream libraries beyond the helpers listed below (follow-up ticket if wanted)

## Target API (draft, the ADR fixes the names)
```kotlin
import gokotlin.concurrent.*

fun main() {
    val (ctx, cancel) = background().withTimeout(2.seconds)   // ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
    defer { cancel() }

    val results = Chan<String>(urls.size)
    group(ctx) { gctx ->                                       // WaitGroup + first-failure cancel (errgroup semantics, stdlib only)
        for (u in urls) go { results.send(fetch(gctx, u)) }    // wg.Go(func() { ... })   (Go 1.25+)
    }                                                          // waits for all, rethrows the first failure
    results.close()
    for (r in results) println(r)

    select {
        onReceive(results) { println(it) }
        onDone(ctx) { println("timed out: ${ctx.err()}") }     // case <-ctx.Done():
        onAfter(100.milliseconds) { }                          // case <-time.After(100 * time.Millisecond):
    }

    val mu = Mutex()
    mu.withLock { counter++ }                                  // mu.Lock(); defer mu.Unlock() in a func literal or inlined block
}
```

Candidates for the ADR to accept or drop: `background()`, `withCancel` / `withTimeout` / `withDeadline` / `withValue` returning `(ctx, cancel)`; `group(ctx) { }` and `group { }` without a context; `onDone(ctx)`, `onAfter(d)`, `onTick(ticker)` select cases; `Mutex`, `RWMutex` (`withLock`, `withRLock`), `Once`, `atomic` `Int`/`Long`/`Boolean`/reference; `WaitGroup.go { }`; helpers `fanOut`, `merge` only if they compile to plain readable Go.

## Owner decisions (2026-12-07): the proposed defaults are accepted
ADR-0039 records these as decided; the research step fixes only the remaining API names.
1. **Exceptions in a bare `go { }`:** unchanged Go semantics, an uncaught exception crashes the process. Structured failure handling is `group { }`, which recovers per goroutine, cancels the group context and rethrows the first failure after `Wait`.
2. **Package name:** `gokotlin.concurrent` (`stdlib/ext/concurrent/`).
3. **`go` / `select` / `Chan` stay in `kotlin`** (no import, S5-05 / S5-06); the DSL only adds, nothing moves, nothing breaks.
4. **`ctx` passing is explicit:** `group(ctx) { gctx -> }`, functions take `ctx: Context` like Go; no hidden receiver context.

## Deliverables
- `docs/adr/0039-go-native-concurrency-dsl.md` (new)
- `stdlib/ext/concurrent/*.kt` (new)
- `tests/golden/concurrent_*` (new, `.race` marker), `tests/e2e/concurrent_fanout/` (new)
- `docs/dialect.md`, `../gokotlinDocs/src/content/docs/guide/{concurrency,coroutines}.mdx`, `decisions/coroutines.md` (or a new `decisions/concurrency.md`), `reference/agents.md` (recommend the Go-native track first), `documentation-static/` republished

## Acceptance criteria
- [x] ADR-0039 written with decisions 1-4 as decided (owner 2026-12-07) and the final API names; owner accepts the names before the scout starts
- [x] every DSL construct has a golden case; generated Go is the hand-written form (no `rt` wrapper where a Go statement exists), `gofmt -l` empty, `go vet` clean, golden cases run under `-race`
- [x] `group(ctx)` cancels the remaining goroutines on the first failure and rethrows it; a golden case shows a Go library call returning early on that cancellation
- [x] e2e app: HTTP fan-out with timeout and a failing shard, `go test -race` green
- [x] coroutine goldens unchanged (`./gradlew goldenTest` green); `ch.asGo()` / `asChannel()` interop shown in one golden
- [x] docs: dialect.md, docs site pages and agent reference updated, site republished
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Reuse the ADR-0038 `stdlib/ext` packaging and the P-98 lessons (Q431 lambda splice into Go calls, Q432).
- `sync.WaitGroup.Go` exists since Go 1.25; the supported range is 1.26+ (ADR-0034), so it can be used directly.
- `select` case extensions must keep the P-31 jump rules (`break`, `return@onDone`).
- Bound stubs for `context`, `time`, `sync`, `sync/atomic` come from gokt-bind; the DSL is a thin inline layer over them.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-07
- Summary: `gokotlin.concurrent` (`stdlib/ext/concurrent/Concurrent.kt`): durations, `background()` / `todo()`, `withCancel` / `withTimeout` / `withDeadline` / `withValue` (destructure to `ctx, cancel := context.With...`), `Mutex` / `RWMutex` `withLock` / `withRLock`, `Once.doOnce`, atomic aliases, `ticker(d)`, `group(ctx) { gctx -> go { } }` and `group { }` on the new `rt.Group` (errgroup semantics for Kotlin exceptions, `rt/group.go` + table-driven `-race` test), and the `select` cases `onDone(ctx)` / `onAfter(d)` / `onTick(ticker)` (bodiless `SelectScope` extensions read by `IrToGo.selectClauses`; the temporaries of an inlined case argument are declared before the `select`). ADR-0039 (decisions 1-4 as decided, "Names for owner review" section), goldens `concurrent_context`, `concurrent_select`, `concurrent_sync`, `concurrent_group` (a Go library call, `net/http` on `gctx`, returns early on the first failure), `concurrent_coroutine_interop` (`asGo()` / `asChannel()`), all with the `.race` marker; e2e `tests/e2e/concurrent_fanout` (HTTP fan-out, deadline, failing shard) under `go test -race`; `docs/dialect.md` section "Concurrency (Go-native)" before the coroutine overview and the overview table points to it; docs site `guide/concurrency`, `guide/coroutines` reframed as the Kotlin track, `decisions/concurrency`, `reference/agents`, `reference/dialect-rules` D18, `interop/channels`, republished into `documentation-static/`.
- Deviations from ticket/spec (+ ADR link): ADR-0039 sections 1 and 2. The all-inline rule of ADR-0038 now allows `external` stub declarations (non-null `Context` constructors without `rt.NotNil` / `rt.Pair`; `rt.Group`'s type) and bodiless inline `SelectScope` extensions; `rt.Group` is the one new `rt` type (the ticket allowed it only if the ADR showed it was needed: the member `go` that shadows the top-level `go` and the failure state need a receiver). `fanOut` / `merge` helpers not provided (ticket: only if plain Go). The owner confirms the API names (ADR "Names for owner review"). The ticket's `ctx.err()` in a string template is not possible (it throws, Q440).
- Findings / open questions added to docs/open-questions.md: Q439 (shape of `withLock`), Q440 (`ctx.err()` throws), Q441 (`time.After` has no stub), Q442 (`_this_group` naming).
- Verification: `./gradlew build` (includes `:stdlib:checkStdlibExt`, `goldenTest` 314 passed, `launcherCheck`) green; `./gradlew e2eTest` 10 passed (`concurrent_fanout` included); `(cd rt && go vet ./... && go test -race ./...)` ok; `gofmt -l` of the new goldens and `rt/group*.go` empty; the guide example of the docs site run with `gokt-jvm run`; `pnpm run publish` ok.

- Owner confirmation (2026-12-07): API names of ADR-0039 accepted.
