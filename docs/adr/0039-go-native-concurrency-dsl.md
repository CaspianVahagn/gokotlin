# 0039 · Go-native concurrency DSL `gokotlin.concurrent`

## Status

Accepted (P-99, owner decisions 2026-12-07; API names and the P-100 bridge `runSuspending` (scope-less) confirmed by the owner 2026-12-07)

## Date

2026-12-07

## Context

Goroutines, channels, `select` and `context.Context` are part of Go and its runtime. Kotlin coroutines (ADR-0029) are a library on top of Kotlin, mapped onto goroutines for Kotlin developers and for ported kotlinx code. Today the raw Go primitives exist (`go { }`, `defer { }`, `Chan<T>`, `select`, `WaitGroup`: S5-05, S5-06, P-31), and the stubs of `context`, `sync`, `sync/atomic` and `time` are bound (S5-04). What is missing is the small layer that makes the Go way pleasant: a deadline or cancellation that reaches the Go libraries, structured waiting with the first failure (what `errgroup` does in Go), `select` on a context or a timer, locks with a block. Without it, anything with cancellation or timeouts pushes the user to `runBlocking` / `suspend`, which hides the `ctx` that every Go library expects.

The ADR-0038 mechanism (`stdlib/ext/<name>/`, compiler-shipped, added on import, all-inline) is the vehicle. This ADR fixes what the DSL contains, the four owner decisions, and the three places where the all-inline rule needed a precise reading.

## Decision

### Owner decisions (2026-12-07, final)

1. **An exception in a bare `go { }` is Go's rule:** an uncaught exception ends the process (`rt.Uncaught` only guards `main`). Structured failure handling is `group { }`, which recovers per goroutine, cancels the group context and rethrows the first failure after the wait.
2. **Package `gokotlin.concurrent`**, `stdlib/ext/concurrent/Concurrent.kt`.
3. **`go`, `defer`, `Chan`, `select` stay in `kotlin`** (no import). The DSL only adds; nothing moves and no existing program changes.
4. **`ctx` is passed explicitly:** `group(ctx) { gctx -> }`, functions take `ctx: Context` first like in Go. No hidden receiver context.

### The surface

| Kotlin (`import gokotlin.concurrent.*`) | Go |
|---|---|
| `2.seconds`, `nanoseconds`, `microseconds`, `milliseconds`, `minutes`, `hours` (`Int` and `Long`) | `2 * time.Second` (`go.time.Duration`) |
| ~~`background()`, `todo()`~~ (P-162: removed, the stub's `go.context.background()` is non-null since P-160) | `context.Background()`, `context.TODO()` (non-null `Context`) |
| `val (ctx, cancel) = parent.withCancel()` / `withTimeout(d)` / `withDeadline(t)` | `ctx, cancel := context.WithCancel(parent)` / `WithTimeout(parent, d)` / `WithDeadline(parent, t)` |
| `parent.withValue(key, value)` | `context.WithValue(parent, key, value)` |
| `mu.withLock { }` (`Mutex`, `RWMutex`), `rw.withRLock { }` | `Lock()` ... `defer Unlock()` in a func literal, `RLock()` / `RUnlock()` |
| `once.doOnce { }` | `once.Do(func() { })` |
| `AtomicLong`, `AtomicBoolean`, `AtomicRef<T>` | type aliases of `atomic.Int64`, `atomic.Bool`, `atomic.Pointer[T]` |
| `wg.go { }` (stub member, no DSL code) | `wg.Go(func() { })` (Go 1.25+, the range is 1.26+, ADR-0034) |
| `group(ctx) { gctx -> go { } }`, `group { go { } }` | `g := rt.NewGroup(ctx)`, `gctx := g.Context()`, `g.Go(func() { })`, `g.Wait()` |
| `select { onDone(ctx) { }; onAfter(d) { }; onTick(ticker) { } }` | `case <-ctx.Done():`, `case <-time.After(d):`, `case <-ticker.C:` |
| `ticker(d)` | `time.NewTicker(d)` (non-null) |

`Mutex`, `RWMutex`, `Once`, `WaitGroup`, `Context`, `CancelFunc`, `Ticker` and the atomic types are the bound Go stubs, not new types; the DSL adds only inline extensions. The Kotlin `kotlinx.coroutines.sync.Mutex` is another type; `mu.withLock { }` on a `go.sync.Mutex` resolves to the DSL.

### 1. Where the all-inline rule of ADR-0038 is read more precisely

ADR-0038 says an extension emits no Go of its own. Two kinds of declaration besides `inline` fit that purpose and are now allowed by `ExtSources.notInline`:

- **`external` declarations**: a binding stub written by hand, `@GoName(name = "Background", pkg = "context", results = 1) external fun background(): Context`. It is the call of a Go function and emits nothing. The reason is nullability: the generated stubs return `Context?` (a Go interface can be nil) and `Pair<Context?, CancelFunc>`, so a constructor written as an inline wrapper (`Pair(c!!, cancel)`) allocates a `rt.Pair` and wraps `rt.NotNil`. With a stub whose types say non-null, `val (ctx, cancel) = parent.withTimeout(d)` is `ctx, cancel := context.WithTimeout(parent, d)` (golden `concurrent_context`). The `external` function has a long name (`contextWithTimeout`) and the user-facing form is an inline extension that calls it (`parent.withTimeout(d)`), because an `external` extension function is not allowed by Kotlin.
- **Case functions without a body**: `inline fun SelectScope.onDone(ctx: Context, block: () -> Unit): Unit` has no body, like the members of `SelectScope` in the stdlib (Chan.kt). A call is read in place by the `select` lowering (`IrToGo.selectClauses`), which now accepts these three extensions of package `gokotlin.concurrent` next to the members of `SelectScope` and writes `<-ctx.Done()`, `<-time.After(d)`, `<-ticker.C`. A body that delegated to `onReceive` would have been inlined before the lowering sees it (the cases would be variables and blocks, not calls), and `time.After` has no Kotlin stub (its `Time` result is by value). The jump rules of P-31 (`break`, `continue`, `return`, `return@onDone`) are those of the other cases: the case lambda is read by the same code (golden `concurrent_select`).

### 2. `group`: one small `rt` type

`group(ctx) { gctx -> go { } }` needs (a) `go { }` inside the block to mean the goroutine of the group, and (b) a place for the state: the first failure, the cancel function, the wait. A class would break the all-inline rule, and the other options were worse:

- **A local function value `go`** (`group(ctx) { gctx, go -> go { } }`) is Kotlin's way to shadow the top-level `go`, but each call becomes a closure call and the Go is not what one writes.
- **`sync.WaitGroup` as the receiver** (`wg.go { }` is `wg.Go`): the member wins over any extension, so there is nowhere to recover and to store the failure.
- **The receiver carrying the state** needs a struct: `rt.Group` (`rt/group.go`, about 30 lines, errgroup semantics for Kotlin exceptions), declared in the extension as an `external class` stub (`@GoName(pkg = "github.com/CaspianVahagn/gokotlin/rt")`). Its `go` member is `@GoName("Go")`, so inside `group { }` the implicit receiver's member `go { }` is chosen before the top-level `kotlin.go`: this is the Kotlin resolution rule (members of an implicit receiver before top-level functions), the same mechanism that makes `get(...)` inside `routes { }` the mux's. The raw goroutine inside a group is still available as `kotlin.go { }`.

`rt.Group` semantics: `NewGroup(parent)` makes a child context with `context.WithCancel`. `Go(f)` is `sync.WaitGroup.Go` with a `recover` in the goroutine: the recovered value goes through `ToThrowable` (a Kotlin exception is itself, a Go runtime error is its Kotlin kind, a Go `error` thrown by a stub call is a `GoError`), the first one is stored once (`sync.Once`) and cancels the context. `Wait()` waits for all goroutines, cancels the context (as errgroup does, so resources tied to it are released) and `panic`s the stored failure in the waiting goroutine, so the caller's `try` / `catch` sees the original exception object and its stack. Later failures are dropped (errgroup does too); a goroutine that sees the cancellation usually fails with its own `GoError` of `context.Canceled`, which loses to the first failure. `group { }` without a context is `group(background()) { }`. It is not a hidden receiver context: the block gets no `ctx`, it only joins and collects the failure.

The inline `group` is, in Go, `_this_group := rt.NewGroup(ctx); gctx := _this_group.Context(); ...; _this_group.Wait()` in a block. No `rt` call is made when no group is used. `rt.Group` has a table-driven test under `-race` (`rt/group_test.go`).

### 3. Statement shape of `withLock`

`withLock` is the same `try` / `finally` as `kotlinx.coroutines.sync.Mutex.withLock` (P-32) and gets the same Go: `m.Lock()` then a func literal `defer m.Unlock()` around the block. The existing lowering of an inline function with `return` inside `try` / `finally` adds a `for { ... break }` shell around it. A statement-shaped form (`m.Lock(); defer m.Unlock()` in the function itself) is not possible all-inline (`defer` would run at the end of the caller). Not changed here (Q439).

### What is not in the DSL

`fanOut` / `merge` / pipeline helpers (the ticket allowed them only if they compiled to plain readable Go; they need generic goroutine-owning code, which is an `rt` library: follow-up if wanted), `errgroup.SetLimit` (a semaphore: `Chan<Unit>(n)` does it), `golang.org/x/sync` (out of scope). Coroutines are unchanged: `asGo()` / `asChannel()` make the two tracks meet at the channel (golden `concurrent_coroutine_interop`).

### Bridge to suspend code (P-100)

Goroutine code can call a `suspend` function with the Go context it has: `runSuspending(gctx) { api.fetchUser(id) }`. A suspend function already is `func F(ctx context.Context, ...)`, so the bridge is a call of the block with a context and nothing else. `suspend` stays out of the DSL (decision 4: `ctx` is explicit); this is only the crossing point, the Go-to-suspend direction paired with `goContext()` (suspend to Go).

- **Where.** Two declarations. `gokotlin.internal.callSuspending<C, T>(ctx: C, block: suspend () -> T): T` is a `@GoIntrinsic("$1($0)")` in `stdlib/src` (package `gokotlin.internal`, not the kotlinx API package) (an ext source cannot name an intrinsic, and `stdlib/src` cannot see the `go.context.Context` stub, so the context type is a type parameter, as for `goContext<C>()`). `gokotlin.concurrent.runSuspending(ctx: Context, noinline block: suspend () -> T): T` is the typed `inline` wrapper in the ext (ADR-0038: inline only). The user imports `gokotlin.concurrent.*`.
- **Name.** `runSuspending` (reads like `runBlocking`, says what it does). Not `withContext`: that is the `kotlinx.coroutines` name with a `CoroutineContext` and other semantics.
- **Scope.** Scope-less: the block is `suspend () -> T`, no `CoroutineScope` receiver, no `rt.Scope`, no `rt.RunBlocking`. A block that needs `launch` / `async` writes `coroutineScope { }` inside; that scope is rooted at the given context (`rt.CoroutineScope(ctx, ...)`), so the cancellation still arrives.
- **Go.** `func(ctx context.Context) User { return FetchUser(ctx, id) }(gctx)`: the block is a func literal that is called at once with the context, not a temporary. A plain `FetchUser(gctx, id)` would need the lowerer to rename the implicit `ctx` of the block's calls; not done (Q443). The splice of the lambda into its single use (Q431) was widened by this one callee (`ReturnableBlocks.passedOnce`).
- **Failures.** An exception of the suspend code is thrown by the call, so a `group` stores it as the first failure; a cancelled context makes `delay` and the Go calls given `goContext()` return early, the cancellation exception is the failure of that goroutine (the group's first failure is the one that caused it).

## Consequences

- A new extension `stdlib/ext/concurrent/`, added when a source says `import gokotlin.concurrent.*` (header `// gokt-ext-go: context sync sync/atomic time`). A project without the import is byte-identical to before; the coroutine goldens are unchanged.
- `ExtSources.notInline` accepts `external` declarations; `IrToGo.selectClauses` accepts the three case extensions; `rt/group.go` is new.
- ~~Importing `go.context.*` together with `gokotlin.concurrent.*` makes `background()` ambiguous; `seconds` and friends clash with the ones of `gokotlin.http`.~~ Resolved in P-162 (amendment below): `background()` / `todo()` are the stub's only, the durations are this package's only.
- `ctx.err()` of the stub is a call that throws a `GoError` when the context is done (its Go result is an `error`): `try { ctx.err() } catch (e: GoError)` is how a done context is told apart in Kotlin. Not changed (stub rule, ADR-0009).
- The cost of an inlined argument is a temporary: `parent.withTimeout(2.seconds)` is `_t1 := parent`-style temporaries before the Go call (`_t2 := time.Second * 2`). That is the inliner's rule for every inline function, not specific to the DSL.

## Alternatives considered

- **Put the DSL in `kotlin` (no import):** rejected by owner decision 3 (the new names would shadow user names and break programs).
- **`group` on top of `golang.org/x/sync/errgroup`:** an external dependency for 30 lines, and errgroup returns `error` values, not Kotlin exceptions.
- **`group` as `suspend`, built on `coroutineScope`:** hides the context and drags the coroutine runtime into the Go-native track, which is what this DSL avoids.
- **Select cases as inline wrappers over `onReceive(ctx.done()!!)`:** inlined before `IrToGo` reads the `select`; see section 1.
- **Inline `Pair(c!!, cancel)` context constructors:** allocate a `rt.Pair`, wrap `rt.NotNil`; see section 1.

## Names (confirmed by the owner 2026-12-07)

Chosen in P-99 and confirmed by the owner on 2026-12-07, together with `runSuspending(ctx) { }` of P-100 (scope-less block). A later rename is mechanical (ext file, goldens, docs).

- Package `gokotlin.concurrent` (decided), file `Concurrent.kt`.
- Context: `background()`, `todo()` (removed in P-162: the stub's are non-null since P-160), `parent.withCancel()`, `withTimeout(d)`, `withDeadline(t)`, `withValue(key, value)`. Kept the Go names in lowerCamel; the receiver form (`parent.withTimeout(d)`) rather than the Go argument form (`withTimeout(parent, d)`, which the stub already has).
- Group: `group(ctx) { gctx -> go { } }`, `group { go { } }`, type `Group` with members `go`, `context()`, `wait()`, `newGroup(ctx)`.
- Select cases: `onDone(ctx)`, `onAfter(d)`, `onTick(ticker)`; `ticker(d)` for `time.NewTicker`.
- Locks: `withLock`, `withRLock` (kotlinx names); `once.doOnce { }` (not `run`, which is the Kotlin scope function).
- Atomics: aliases `AtomicLong`, `AtomicBoolean`, `AtomicRef<T>` (the `java.util.concurrent.atomic` names; the stub types `go.sync.atomic.Int32` etc. work as well). There is no `AtomicInt`: Kotlin `Int` is Go `int` (D1, 64-bit) and Go has no `atomic.Int` for `int`, so an `atomic.Int32` alias would wrap at 2^31 and need `int32(...)` / `int(...)` conversions at every use; `AtomicLong` (`atomic.Int64`) is the counter.
- Durations: `Int.seconds` and the rest, ~~duplicated from `gokotlin.http` on purpose~~ (P-162: declared here only, `gokotlin.http` has no copy).
- Left out on purpose: `withCancelCause`, `withoutCancel`, `afterFunc`, `Timer`, `fanOut`, `merge`.

## Amended in P-162 (2026-12-10): one declaration per name

Genki findings GK-021 / GK-030: `import go.context.*` + `import gokotlin.concurrent.*` + `import gokotlin.http.*` made both `background()` and `5.seconds` ambiguous, and the Kotlin error listed two identical-looking candidates without their packages. Kotlin has no re-export, and two declarations of the same name and signature that reach a file through star imports are always ambiguous (K2 only merges equivalent candidates with the same `CallableId`), so the fix is to keep one declaration of each name:

- **`background()` / `todo()` removed from `gokotlin.concurrent`.** Since P-160 (ADR-0048) the stub's `go.context.background()` / `todo()` return a non-null `Context` (built-in `bind.nonNull`), which was the reason for the hand-written `external` copies (section 1, "`external` declarations"). The copies are gone; a program writes `import go.context.background` (or `go.context.*`). `group { }` without a context calls `go.context.background()`. Cost: the Go is `rt.NonNil(context.Background(), "context.Background")` instead of `context.Background()` (ADR-0048 checks every listed result; for the context roots, which Go never returns nil, see Q508). The constructors (`contextWithCancel` & co.) stay: their names do not clash and they keep `parent.withTimeout(d)` free of the `rt.NonNilResults` check.
- **The durations live only here.** `gokotlin.http` no longer declares `Int.seconds`, `milliseconds`, `minutes`, `microseconds` (`Int`, `Long`); the timeout fields of the http DSL take the ones of this package (`import gokotlin.concurrent.seconds`). This package keeps them because it had the full set (`nanoseconds` .. `hours`) and most users (the launcher, genki and the goldens already imported `gokotlin.concurrent.seconds` as the workaround). The "Names" entry "duplicated from `gokotlin.http` on purpose" is withdrawn. A separate `gokotlin.time` was considered: it would have broken every user of both extensions instead of the http-only ones, and the three star imports of the finding would still not have given `5.seconds`.
- **Guard.** `StdlibExtCheckTest` (`:stdlib:checkStdlibExt`) fails when two extensions declare the same top-level name with the same receiver (and parameter types), or when an extension declares a top-level function that one of its Go stubs declares with the same parameter types.
- **Ambiguity message.** A clash that remains (two Go packages, `go.fmt.*` and `go.log.*` with `println`) keeps Kotlin's `OVERLOAD_RESOLUTION_AMBIGUITY`, with each candidate qualified and the imports that choose one (`frontend/AmbiguityMessages.kt`, ADR-0001 amendment of P-162).

Rejected: `@kotlin.internal.LowPriorityInOverloadResolution` on the copies (keeps old imports working, but it is a stdlib-internal annotation that the IDE, which analyses a program against the stdlib as another module, reports as invisible, and it hides which declaration a call uses); resolving `gokotlin.*` before `go.*` in the frontend (a change of Kotlin's resolution order that the IDE would not share).
