# P-100 · Bridge from the Go-native track into suspend code: call a suspend function with an explicit Go `Context`

| Field | Value |
|---|---|
| Stage / WP | post-POC (owner request 2026-12-07) |
| Depends on | P-99 (done), P-27 / P-34 (suspend representation, `goContext()`) |
| Route | scout |
| Spec | docs/dialect.md#coroutines-suspend-and-runblocking-p-27-adr-0029, #concurrency-go-native; ADR-0029 §1, §4; ADR-0039 |

## Goal
Goroutine code (`gokotlin.concurrent`) can call an existing `suspend` function (a library or ported kotlinx-style module) with the Go `Context` it already has, so a group's deadline and first-failure cancellation reach the suspend code and its exceptions reach the group. Zero runtime cost: a `suspend fun f(a)` already is `func F(ctx context.Context, a)`.

## Why
The two tracks share one Go representation, but the bridge is one-sided:
- suspend -> Go: `goContext()` (free).
- Go -> suspend: only `runBlocking`, which starts a new root scope from `context.Background()`: the caller's deadline and cancellation are lost.

`suspend` itself is NOT added to the DSL (no implicit `ctx`, no suspend-aware `go { }`): ADR-0039 decision 4 (explicit `ctx`) stands. This ticket adds only the crossing point, which keeps "coroutines as escape hatch" usable from the recommended track.

## Target API (name to confirm by the owner in the completion report)
```kotlin
import gokotlin.concurrent.*

group(ctx) { gctx ->
    for (id in ids) go {
        val user = runSuspending(gctx) { api.fetchUser(id) }   // api.fetchUser is a suspend fun
        results.send(user)
    }
}
```
- Default name `runSuspending(ctx) { }` (reads like `runBlocking`, says what it does). Not `withContext`: that name is taken by `kotlinx.coroutines.withContext(CoroutineContext, ...)` with other semantics (stdlib/src/kotlinx/coroutines/Coroutines.kt:192).
- The block is a `suspend () -> T`; inside it the suspend calls get the given Go context as their `ctx`.
- Target Go: `user := api.FetchUser(gctx, id)` (block spliced, ctx substituted). Acceptable fallback if splicing is not possible: `func(ctx context.Context) User { return api.FetchUser(ctx, id) }(gctx)`. No `rt.Scope`, no `rt.RunBlocking`.
- `launch` / `async` need a `CoroutineScope`: decide in the ADR amendment whether the block also gets a scope (`suspend CoroutineScope.() -> T`, then it is `coroutineScope` rooted at the given ctx, i.e. `rt.CoroutineScope(gctx, ...)`) or stays scope-less. Default: scope-less plain call; a user who needs `launch` writes `coroutineScope { }` inside the block.

## Scope
- in: the bridge function (ext `gokotlin.concurrent`, or stdlib `kotlinx.coroutines` if the all-inline / stub constraints of ADR-0038 require it; record where and why), lowering support if needed, goldens, docs
- out: implicit context passing in the DSL; any change to coroutine semantics or to `runBlocking`

## Deliverables
- bridge declaration + any backend change
- `tests/golden/concurrent_suspend_bridge/` (new, `.race`): (a) suspend function called with a group's `gctx`; (b) the group's first failure cancels the suspend call (`delay` or a Go call with `goContext()` returns early); (c) an exception thrown in the suspend code is rethrown by `group`; (d) a deadline from `withTimeout(d)` reaches the suspend code
- ADR-0039 amendment (section "Bridge to suspend code") with the name and the scope decision
- `docs/dialect.md` (Concurrency (Go-native) section + the coroutine `runBlocking` section: "from goroutine code use the bridge, not `runBlocking`")
- docs site: `guide/concurrency.mdx` (section "Calling suspend code"), `guide/coroutines.mdx` (pointer), `reference/agents.md` (idiom row), `decisions/concurrency.md` (why the bridge, why no `suspend` in the DSL); republish

## Acceptance criteria
- [x] golden `concurrent_suspend_bridge` covers (a)-(d); generated Go is a direct call with the given context (or the documented fallback), no `rt` scope; `gofmt -l` empty, `go vet` clean, runs under `-race`
- [x] existing coroutine and `concurrent_*` goldens unchanged (`./gradlew goldenTest` green), `./gradlew build` green (incl. `:stdlib:checkStdlibExt`)
- [x] docs updated as listed, site republished, examples run for real
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Calling a suspend function from a non-suspend lambda is a frontend error, so the bridge's block parameter must be a suspend lambda and the bridge itself non-suspend (like `runBlocking`). Look at how `runBlocking` / `rt.RunBlocking` binds the block's `ctx` parameter (dialect.md "Coroutines: suspend and runBlocking" table) and at Q431 (splice of a lambda into its single use).
- `goContext<C>()` (Coroutines.kt:257) is the opposite direction; mention both in the docs as a pair.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-07
- Summary: `gokotlin.concurrent.runSuspending(ctx: Context, noinline block: suspend () -> T): T` (ext, inline) over `gokotlin.internal.callSuspending<C, T>` (`@GoIntrinsic("$1($0)")` in stdlib/src, generic in the context type like `goContext<C>()`). Scope-less. Go: `func(ctx context.Context) T { return F(ctx, id) }(gctx)`. One backend change: `ReturnableBlocks.passedOnce` also accepts `callSuspending`, so the lambda is spliced into the call (no `_t1 :=` temporary). Golden `concurrent_suspend_bridge` (`.race`) covers (a) to (d).
- Deviations from ticket/spec (+ ADR link): the fallback form of the Go, not `F(gctx, id)` (Q443); ADR-0039 section "Bridge to suspend code".
- Findings / open questions added to docs/open-questions.md: Q443.
- Verification: `./gradlew goldenTest -Pcase=concurrent_suspend_bridge` PASS; `./gradlew build` (315 goldens, checkStdlibExt, launcherCheck) green; `./gradlew e2eTest` green; docs example run with `gokt-jvm run`; docs site republished.

- Owner confirmation (2026-12-07): name `runSuspending` and the scope-less block accepted.
