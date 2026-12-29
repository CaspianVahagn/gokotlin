# 0029 · Coroutines on goroutines: `suspend`, scopes, cancellation, channels, `select`, `Flow`

## Status

Accepted (owner decisions 2026-12-03: every recommended option was taken, see "Decisions")

## Date

2026-12-03

## Context

Plan D18 says: `suspend` functions are blocking functions on goroutines, cancellation is a `context.Context`, there is no continuation-passing transform. Plan S7 lists the surface (S7.1-S7.8); Q153 (non-local jumps out of `select` cases) and Q154 (channel variance, direction markers) are parked on this ticket. This ADR fixes the representation and the library, and cuts the work into the sub-tickets P-27 to P-35.

### Spike evidence (what was run, 2026-12-03, nothing committed)

| Spike | Result |
|---|---|
| `irDump` of `suspend fun`, a `suspend () -> Int` parameter, a suspend lambda | `FUN ... [suspend]` with the **untouched** body (no `Continuation` parameter, no state machine); the function type arrives as `kotlin.coroutines.SuspendFunction0<Int>`; the lambda is `FUN LOCAL_FUNCTION_FOR_LAMBDA ... [suspend]`. The frontend synthesises `SuspendFunctionN` itself (as `FunctionN`, `docs/research/s0-01-builtins.md`): **our stdlib needs no `Continuation`, no `kotlin.coroutines` declarations**. |
| A `kotlinx.coroutines` package written as plain Kotlin (`CoroutineScope`, `launch`, `async`, `await`, `delay`, `coroutineScope` taking `suspend CoroutineScope.() -> T`) and a user `suspend fun app()` / `suspend fun main()` using them | Compiles through FIR to IR. Lambdas with receivers: `@[ExtensionFunctionType] SuspendFunction1<CoroutineScope, T>`, the receiver is the lambda's `$this$async` parameter. `suspend inline fun`: `[inline,suspend]`. An inline lambda inside a suspend function may call suspend functions (frontend rule), and `try { work() } finally { delay(1) }` and `for` loops arrive as ordinary IR. |
| `fun plain() { work() }` (suspend call from a non-suspend function) | The **frontend** reports `Suspend function 'suspend fun work(): Int' can only be called from a coroutine or another suspend function.` with `.kt:line:col`: the "calling suspend from non-suspend = diagnostic" rule costs nothing. |
| `select` DSL with `inline fun select`, `inline fun SelectScope.onReceive(..., block)` and `return v` / `break` / `continue` in the case lambdas inside `while (true)` | Accepted by the frontend; IR has `RETURN` / `BREAK` / `CONTINUE` inside the case lambda (non-local break/continue are stable Kotlin since 2.2; we are on 2.5.0). This is the Q153 mechanism. |
| `goldenTest` of a `suspend fun fetch(n)` and `suspend fun main()` **as the compiler is today** | Compiles and runs: `suspend` is ignored and emitted as a plain function. Nothing is wrong yet but nothing is right either: P-27 must switch the representation on (and, until then, a diagnostic for `suspend` would be safer: Q247). |
| Throwaway Go program (`/tmp`, `go test -race`): an `rt.Scope` with `Launch`, `CoroutineScope(ctx, body)`, `Delay(ctx, d)`; one child panics, a sibling sleeps in `Delay` | The sibling is cancelled through `context.WithCancelCause`, the scope waits (`WaitGroup`), the **first** panic value is re-panicked in the caller's goroutine, race detector clean. Finding: a cancelled sibling unwinds with its own `CancellationException` panic that the scope's `recover` must **not** record as a failure (Q248). |

## Decision

### 1. `suspend` representation

`suspend fun f(a: A): R` is `func F(ctx context.Context, a A) R`. A `ctx` is the first parameter of every suspend function, method and function value. There is no state machine, no `Continuation`; the goroutine blocks.

```mermaid
flowchart LR
  K1["suspend fun f(a: Int): R"] --> G1["func F(ctx context.Context, a int) R"]
  K2["suspend (A) -> R"] --> G2["func(ctx context.Context, a A) R"]
  K3["suspend CoroutineScope.() -> R"] --> G3["func(ctx context.Context, s *rt.Scope) R"]
  K4["call f(1) in a suspend body"] --> G4["F(ctx, 1)"]
```

- A call to a suspend function inside a suspend body passes the **innermost** `ctx` (a suspend lambda has its own parameter named `ctx`, shadowing the outer one: legal Go, and exactly the child context of the builder).
- Interface, abstract and open `suspend fun`s are methods with the `ctx` first parameter; overriding follows the same rule; a suspend function value and a plain function value are different Go types, as in Kotlin (no subtyping).
- A suspend function is not "coloured" in Go: calling it from non-suspend Go code (the S6.6 export) is `F(ctx, …)` with any context. Calling it from non-suspend **Kotlin** is the frontend's diagnostic (spike), nothing to build. `runBlocking { }` is the bridge.
- `suspend fun main()` is `func main() { defer rt.Uncaught(); rt.RunMain(func(ctx context.Context) { … }) }` (exit status 2 on an uncaught exception, as today). `fun main` + `runBlocking` is the same through `rt.RunBlocking`.
- The name `ctx` is reserved inside suspend functions: a user parameter or local called `ctx` is renamed by `GoNaming` (`ctx_`), like a keyword.
- `suspend inline fun` stays inline (InlinePhase); a suspend lambda passed to an inline function is inlined into the suspend caller as today's inline lambdas.
- Callable references to suspend functions and suspend `operator`/delegate conventions: diagnostic in P-27, listed as out of scope.
- Type mapping (TypeMapper): `SuspendFunctionN<…>` becomes the func type above; `CoroutineScope` is `*rt.Scope` (a marker type like `Chan`); `Job` is `*rt.Job`; `Deferred<T>` is `*rt.Deferred[T]`.

### 2. API surface and package

Names are **`kotlinx.coroutines`** (and `kotlinx.coroutines.channels`, `.flow`, `.sync`), so that Kotlin code and tutorials read the same. They are written in Kotlin in `stdlib/` with `@GoIntrinsic` calls into `rt`, like `Chan`. The frontend needs no more than a source declaration (spike). The set, with its Go form (everything else is a "not in the subset" diagnostic from the stdlib not declaring it):

| Kotlin | Go | Notes |
|---|---|---|
| `runBlocking { }` | `rt.RunBlocking(func(ctx, s) T)` | blocks the calling goroutine; root scope on `context.Background()` |
| `coroutineScope { }` | `rt.CoroutineScope(ctx, func(ctx, s) T) T` | waits for children; rethrows the first failure |
| `supervisorScope { }` | `rt.SupervisorScope(...)` | a failing child does not cancel the siblings |
| `scope.launch { }` | `rt.Launch(s, func(ctx, s))` returns `*rt.Job` | |
| `scope.async { }` / `d.await()` | `rt.Async(s, ...)` / `d.Await(ctx)` | `Deferred<T>` |
| `job.join()`, `cancel()`, `cancelAndJoin()`, `isActive`, `isCompleted`, `isCancelled` | methods of `*rt.Job` | |
| `awaitAll`, `joinAll` | `rt.AwaitAll`, `rt.JoinAll` | |
| `delay`, `yield` | `rt.Delay(ctx, ms)`, `rt.Yield(ctx)` | |
| `withTimeout`, `withTimeoutOrNull` | `rt.WithTimeout(ctx, ms, f)` | `TimeoutCancellationException` |
| `isActive`, `ensureActive()` on `CoroutineScope`; `currentCoroutineContext().ensureActive()` | `s.IsActive()` / `rt.EnsureActive(ctx)` | |
| `withContext(Dispatchers.X) { }` | the block, called with `ctx` | dispatchers: section 5 |
| `withContext(NonCancellable) { }` | the block with `context.WithoutCancel(ctx)` | cleanup in `finally` |
| `Channel`, `produce`, `consumeEach` | section 6 | |
| `Mutex`, `withLock`; `Flow` | sections 8, 9 | |

Not in the subset (not declared, hence a normal "unresolved reference"): `GlobalScope` (Decision 3), `CoroutineScope(context)` factory, `CoroutineContext` elements and `+`, `CoroutineStart`, `Job()` factories, `CoroutineExceptionHandler`, `SharedFlow` / `StateFlow` / `channelFlow` / `callbackFlow`, actors, `Semaphore`, `Dispatchers.Main`, `suspendCoroutine` / `Continuation` (they cannot exist without CPS).

### 3. `rt.Scope`, `rt.Job`, `rt.Deferred[T]`

```mermaid
stateDiagram-v2
  [*] --> Active: Launch / Async / scope entered
  Active --> Completing: body returned, children still run
  Completing --> Completed: all children done, no failure
  Active --> Cancelling: Cancel() / parent cancelled / first failure
  Completing --> Cancelling: first failure
  Cancelling --> Cancelled: children done (cause = CancellationException)
  Cancelling --> Failed: children done (cause = exception)
  Completed --> [*]
  Cancelled --> [*]
  Failed --> [*]
```

`rt.Scope` is an errgroup-like node: `ctx` from `context.WithCancelCause(parent)`, a `sync.WaitGroup` of the children, a mutex-guarded first-failure slot, a list of suppressed failures. Rules, all as in Kotlin:

1. **Structured.** `coroutineScope` / `runBlocking` return only when every child has finished; a `Launch` whose scope has ended is impossible by construction (no `GlobalScope`).
2. **First failure cancels.** A child that panics is recovered by the goroutine wrapper, converted like a `catch` converts it (a non-`Throwable` panic such as a Go nil dereference becomes a `GoError`, S4-03), stored as the scope's cause (first wins; later ones go to `AddSuppressed`, S4-04), and the scope's `ctx` is cancelled with that cause; siblings unwind at their next suspension point.
3. **Rethrown in the parent.** When the scope's body has returned and the children are done, the stored exception is `panic`ked in the **parent's goroutine**, the same object (its stack is the one of the child where it was constructed: the S4-06 trace then shows the real origin). An exception thrown by the scope's own body is the first failure as well.
4. **`async`:** the exception also cancels the parent scope at once (Kotlin semantics), and `await()` rethrows it. In `supervisorScope` it only reaches `await()`.
5. **`CancellationException`** is a Throwable class (ADR-0006 pattern: interface, `Base` struct, `NewCancellationException`) extending `IllegalStateException` as on the JVM, so `catch (e: Exception)` catches it, the well-known trap; `TimeoutCancellationException` extends it. A `CancellationException` that reaches a scope wrapper while the scope is already cancelled is **not** a failure (Q248). `cancel()` of a job cancels with a `CancellationException` cause; a child that ends by cancellation does not cancel its parent.
6. **A child failure in `supervisorScope`** is printed as an uncaught exception (`Exception in thread "main" …`, rt's text and trace) and the program goes on (Kotlin's default handler).
7. Panics that are not exceptions (`runtime.Goexit`, `os.Exit`) are not touched; a plain `go { }` is unchanged (unstructured, an uncaught panic ends the process, D17).

`Deferred[T]` is a `Job` plus a result slot; reading it after `done` is closed needs no lock (happens-before through the channel close), which the `-race` runs check.

### 4. Cancellation, time, and Go calls

- Cancellation is **cooperative**, exactly as `context.Context`: `delay`, channel operations, `await`, `join`, `yield`, `ensureActive()`, `select` in a suspend function and every other rt blocking primitive check `ctx.Done()` and panic with a `CancellationException`. A CPU loop must poll `isActive` (the dialect says so; Go cannot do better).
- `delay(ms)`: `timer := time.NewTimer`; `select` on the timer and `ctx.Done()`; the timer is stopped on the way out (no leak).
- `withTimeout(ms) { }`: `context.WithTimeout`; the `DeadlineExceeded` cause becomes `TimeoutCancellationException` at the `withTimeout` boundary only; a timeout of an inner scope does not cancel the outer one.
- **Passing the context into Go calls** (Decision 4): option B (recommended): explicit. `currentCoroutineContext()` / `coroutineContext` gives a value that converts to `go.context.Context` (`goContext()` in a suspend function is `ctx` itself); the user passes it where the Go function wants it. Option A: gokt-bind emits Go functions whose first parameter is `context.Context` as `suspend fun` without that parameter, and the call site passes `ctx` automatically (then a non-suspend Kotlin caller cannot call them: breaking for existing code, so only behind an opt-in in `gokt.yaml`).
- `runBlocking` has no incoming context: `context.Background()`. SIGINT is not wired to cancellation in this ADR (a `gokt.yaml` flag later).
- `defer { }` and `finally` blocks run while the context may already be cancelled: a suspend call there throws at once; `withContext(NonCancellable) { … }` runs the block with `context.WithoutCancel(ctx)` (Go 1.21+).

### 5. Dispatchers

None exist: every coroutine is a goroutine and the Go scheduler decides. `Dispatchers.Default`, `.IO`, `.Unconfined` are declared as constants and **ignored** (so `launch(Dispatchers.IO)` and `withContext(Dispatchers.IO)` compile and run on the current goroutine tree); `Dispatchers.Main` and `newSingleThreadContext` are not declared. `flowOn` is a no-op. `docs/dialect.md` states it. (Decision 5.)

### 6. `Channel<T>`, `produce`, variance (Q154)

```mermaid
flowchart TD
  C["Chan&lt;T&gt; (S5-06): raw Go chan T, blocks without ctx"] 
  K["Channel&lt;T&gt; (kotlinx): the same Go chan T, suspend ops with ctx"]
  C -- "ch.asChannel() / channel.asGo() (no-op conversions)" --- K
  K --> S["send: select { case ch <- v: case <-ctx.Done(): panic }"]
  K --> R["receive: select { case v, ok := <-ch: ...; case <-ctx.Done() } ; closed -> ClosedReceiveChannelException"]
```

- **Not unified, but the same Go type.** `Chan<T>` stays the raw Go type (zero value on a closed channel, no cancellation). `Channel<T>` / `SendChannel<T>` / `ReceiveChannel<T>` of `kotlinx.coroutines.channels` are Kotlin-semantics views of the same `chan T` / `chan<- T` / `<-chan T`: `send` / `receive` / `receiveCatching` are suspend functions with a ctx-aware `select`, `trySend` / `tryReceive` are `select … default`, `close()` is `close(ch)`, `receive` on a closed channel throws `ClosedReceiveChannelException`. `ch.asGo()` and `chan.asChannel()` are free conversions so that a program mixes both with Go libraries.
- Capacity: `RENDEZVOUS` (0), `n`, `BUFFERED` (64 as Kotlin) map to `make(chan T, n)`. `UNLIMITED` and `CONFLATED` have no Go channel: diagnostic in the first cut (Decision 6).
- `for (x in channel)` is `for x := range ch` when the loop is not in a suspend function (cannot happen for `Channel`), otherwise a `for { select … }` loop that also watches `ctx.Done()`; `consumeEach { }` is the same as an inline function. `produce<T>(capacity) { send(x) }` is `rt.Produce(s, cap, func(ctx, p *rt.ProducerScope[T]))`: a goroutine in the scope, the channel closed when the block ends, with the exception when it failed or was cancelled (amended by P-787, below; before, a failing producer left it open).
- **Variance (Q154): invariant.** `ReceiveChannel<out T>` cannot be sound over `<-chan T` (Go has no covariance, `[]Dog` to `[]Animal` needed a copy in P-17; a channel cannot be copied). Declared invariant; `Channel<Dog>` is not a `ReceiveChannel<Animal>`; an adapter goroutine is `map`-style code the user writes. `is ReceiveChannel` / `as SendChannel` at run time is a diagnostic (a Go type assertion on `chan T` cannot see the direction); upcasts `Channel<T>` to its two directions are the static conversions Go allows. A channel of `Unit` is `chan struct{}` (TypeMapper). Go binding stubs for Go `chan T` parameters keep mapping to `Chan` / `RecvChan` / `SendChan` (S5-04).

### 7. `select` with non-local jumps (Q153)

`select`, `onReceive`, `onReceiveOk`, `onSend`, `default` become `inline` (the case lambdas are inline lambdas): the frontend then allows `return`, `break`, `continue` and labelled `return@label` from a case block (spike). IrToGo keeps recognising the `select` shape and emitting the cases in place (not as closures); what is new is how the jumps are written:

```mermaid
flowchart LR
  A["Kotlin: while (true) { select { onReceive(a) { if (x) break; continue } } }"] --> B["Go: L1: for { _sel1: select { case v := <-a: if x { break L1 }; continue ... } }"]
```

| In a case block | Go |
|---|---|
| `return v` | `return v` (inside a `try` closure: the existing way out of the closure, ADR-0008) |
| `continue` (loop outside the select) | `continue` (or `continue L`) |
| `break` (loop outside the select) | `break L` with `L` the label of that loop: the loop gets a label (the Kotlin label if there is one, else `_l<n>`), because an unlabelled Go `break` would leave only the `select` |
| `return@onReceive` (the old diagnostic) | `break _sel<n>`: the `select` statement gets a label, only when such a jump exists |

In a suspend function, `select` also gets `case <-ctx.Done(): panic(rt.Cancelled(ctx))` and `onTimeout(ms) { }` is `case <-time.After(...)` (a timer variable that is stopped is overkill for this API; `time.After` is fine since Go 1.23). The Go `break`-leaves-select trap thus never reaches user code. Independent of everything else, so this part ships first (P-31).

### 8. `Mutex` and `withLock`

`kotlinx.coroutines.sync.Mutex` is a `*sync.Mutex`; `withLock { }` is inline: `m.Lock()`, the body, `m.Unlock()` on every way out (a `try`/`finally` as the existing lowering writes it; a bare `defer m.Unlock()` would unlock at the function's end, wrong for a block). `lock()` is **not cancellable** (a deviation from Kotlin, documented); not reentrant (as both). The alternative, a `chan struct{}` of capacity 1 with a ctx-aware `select`, is cancellable and slower (Decision 7).

### 9. Minimal cold `Flow`

`Flow<T>` is `func(ctx context.Context, emit func(context.Context, T))` (push style, like ADR-0023's `iter.Seq` but with the context); `flow { emit(x) }` builds one, `collect { }` calls it, and the operators `map`, `filter`, `onEach`, `take`, `drop`, `transform`, `toList`, `first`, `count` are inline functions that wrap the function with a new one (readable, no per-element allocation beyond the closure). `take(n)` stops its upstream by an internal sentinel panic that `take` recovers (Kotlin uses `AbortFlowException`); an exception from the collector propagates through `emit` to the producer, as Kotlin. `flowOn` is the identity, `buffer`, `conflate`, `combine`, `zip`, `stateIn` are out. `launchIn(scope)` is `launch { collect }`.

### 10. Debugging, traces, `-race`

- **Traces (S4-06):** the exception's stack is captured where it is constructed, so a failure that is rethrown in the parent shows the child's frames; the `rt` scope frames are collapsed by the existing filter. The text "frames of goroutines other than the one that threw are not in the trace" stays true; the traces of parent and child are not stitched together.
- **Debugger (S8-11):** `ctx` appears as a variable of every suspend frame: the renderer hides a parameter `ctx` of type `context.Context` and the scope receiver is shown as `this`; the goroutine list already shows goroutines in `.kt` code, which is how every coroutine appears (Q249); step filters must treat `rt.Launch`/`rt.CoroutineScope` closures as glue (P-35).
- **`-race` (S7.8):** every coroutine golden case carries the `.race` marker (exists since S5-06), the rt tests run `go test -race`; golden output must be deterministic, which excludes timing-ordered output: cases synchronise with `join`/`await`/channels and use `delay` only with generous margins and no ordering assertion between delays closer than 100 ms (no virtual-time scheduler is planned, Open decision 9).

### Work plan (sub-tickets)

```mermaid
flowchart LR
  P31["P-31 inline select + non-local jumps"] --> P34
  P27["P-27 suspend representation + runBlocking"] --> P28["P-28 scopes, launch/async, exceptions"]
  P28 --> P29["P-29 cancellation, delay, timeout"]
  P28 --> P30["P-30 Channel, produce"]
  P31 --> P30
  P28 --> P32["P-32 Mutex"]
  P28 --> P33["P-33 Flow"]
  P29 --> P34["P-34 context into Go calls"]
  P29 --> P35["P-35 race gate, debugger, docs"]
  P30 --> P35
  P32 --> P35
  P33 --> P35
```

## Amendments (implementation notes)

- **P-31 (section 7):** the label of a loop that a `break` in a `select` case leaves is the existing S1-04 name (the Kotlin label if there is one, else `loop`, `loop2`, ...), not `_l<n>`: the one machinery names every labelled loop. `return@onReceive` is `break _sel<n>`, numbered by first use. A `return@case` inside a `try` closure of a case leaves the closure first (a flag, as `break` of a loop outside the closure).
- **P-27 (section 1):** `runBlocking` and every later builder with a result `T` exist twice in `rt`, generic and `...Unit` (a Go function type without a result cannot instantiate `func(...) T`); the stdlib declares both through `@GoIntrinsic(target, unitTarget = ...)` (Q253). `rt.Scope` has only the root scope and `Context()` so far. Not supported, with a diagnostic: callable references to suspend functions, `suspend operator` (the frontend rejects the delegate operators itself), SAM conversion to a `fun interface` with a suspend method; suspend members are not part of the erased interface of a star-projected generic class.
- **P-28 (sections 2, 3):** `rt.Job` is a Go **interface** (`*rt.Deferred[T]` implements it, so a `Deferred` goes where a `Job` does: `joinAll(job, deferred)`, `List<Job>`); `Deferred<T>` is `*rt.Deferred[T]`. Every coroutine, `coroutineScope`, `supervisorScope` and `runBlocking` has its own `rt.Scope` (context from `WithCancelCause`, a `WaitGroup` of the children, the first failure under a mutex); `launch` is the method `scope.Launch(…)`, `async` is `rt.Async(scope, …)` (Go methods cannot be generic). A failure is passed to the launching scope **when it happens** (not when the child ends), a later one is added to the first one's suppressed exceptions under one package mutex (`AddSuppressed` is not synchronised). `join` / `await` on the coroutine whose failure cancelled the caller go on and then throw that failure (Q262), so the exception of a scope is the same on every run. A coroutine launched into a scope that is cancelled already does not start (Q260). Not in the ADR table, added: `awaitCancellation()` (what a child does that waits for its cancellation; the tests need it), `rt.ThrowIfCancelled`. `catch (e: Exception)` swallowing the cancellation is the documented trap, shown by golden `cancellation_exception_catch`.
- **P-29 (sections 4, 5):** a `CoroutineContext` is the Go `context.Context`; `Dispatchers.Default` / `.IO` / `.Unconfined` and `NonCancellable` are marker values of `rt` (embedding `context.Background()`), `withContext` ignores all but `NonCancellable` by identity (Q265). `withTimeout` makes its `TimeoutCancellationException` up front, in the frame of the call, and cancels the scope with it as the cause: the suspension points that the deadline interrupts throw that very object, a nested `withTimeout` of an outer deadline passes it on, and an inner deadline never cancels the outer scope. `withTimeoutOrNull` is an inline stdlib function over the pair `rt.WithTimeoutPair`. `delay(Duration)` is not offered (Q263).
- **P-30 (section 6):** `Channel<E>`, `SendChannel<E>`, `ReceiveChannel<E>` are the invariant Kotlin interfaces over `chan E`, `chan<- E`, `<-chan E` (TypeMapper `CHANS`, the same table as `Chan`). **The generated send and receive are small generic rt helpers, not an inline `select`:** `rt.Send(ctx, ch, v)` / `rt.Receive(ctx, ch)` hold the `select` on the channel and `ctx.Done()` (and turn Go's "send on closed channel" panic into `ClosedSendChannelException`); an inline `select` is a statement, but `send` and `receive` are used as values (`println(ch.receive())`) and in expression position the select would need a temporary and a labelled block at every call, which `go vet` and the reader would pay for 20 times per program. `for (x in ch)` is the iterator loop (`rt.NewChannelIterator(ch)`, `HasNext(ctx)` / `Next()`; `ChannelIterator` is a declared interface with a suspend `hasNext`, so the unchanged for-loop lowering of user iterators prints it); `consumeEach` is an inline `for`. `produce` is `rt.Produce(scope, capacity, func(ctx, this *rt.ProducerScope[E]))`; `*rt.ProducerScope[E]` embeds `*rt.Scope` and holds the channel, so `launch`, `isActive` etc. promote and `async` takes it (`rt.Async` takes a `scoper`); where a `CoroutineScope` or a channel is expected IrToGo `exprAs` writes `.Scope` / `.Ch`. The producer's channel is closed when the block **and its children** have ended, also when cancelled; a failing producer cancels the scope first and closes the channel then, with its exception (Q273; P-30 left it open, amended by P-787, below). `ChannelResult<E>` is `*rt.ChannelResult[E]` like `Result`, with inline `getOrNull` / `getOrThrow`. `UNLIMITED` / `CONFLATED` are `@Deprecated(level = ERROR)` constants (the frontend's message names the reason), the type mismatch of `Channel<Dog>` as `ReceiveChannel<Animal>` is the frontend's, and `is` / `as` to a channel type is an IrToGo diagnostic with its own text. **Q154 is resolved: invariant.** `ClosedReceiveChannelException` is a `NoSuchElementException`, `ClosedSendChannelException` an `IllegalStateException` (rt/channel.go, TypeMapper `COROUTINE_EXCEPTIONS`).
- **P-33 (section 9):** `Flow<T>` is the named Go function type `rt.Flow[T]` (`func(ctx, emit func(ctx, T))`), a `FlowCollector<T>` is the `emit` function itself, so `emit(x)` is `this(ctx, x)`. `rt.NewFlow` wraps `emit` with the cancellation check (an endless flow that never suspends ends with its collector). `map`, `filter`, `onEach`, `transform`, `toList`, `count`, `launchIn`, `asFlow` (lists) are inline Kotlin functions over `flow { collect { … } }`; `take`, `drop`, `first` are rt functions (`FlowTake`, `FlowDrop`, `FlowFirst`) because they need the stop and their argument check would otherwise be inlined dead code (`require(1 >= 0)`). The stop is a panic with a `*flowAbort` that each collection makes for itself and only that collection's `take` / `first` recovers; the upstream's `finally` blocks run while it unwinds; a `take` whose stop a `catch` swallowed stops again at the next `emit`. The sentinel is deliberately not a Throwable (the ticket); like Kotlin's `AbortFlowException` it is swallowed by a `catch (e: Exception)` around `emit` in the body (documented, Q275). Invariant types (Q274).
- **P-34 (section 4, decision 4a):** `goContext()` (suspend) and `CoroutineContext.asGo()` are generic in their result, so the type is the one the value goes to, the bound stub's `go.context.Context` (a stub is generated per project, the stdlib cannot name it; Q276); `goContext()` is the bare `ctx` (the intrinsic target `ctx` alone is the value, not a call). Bind needed **no change**: Q250 is answered in Q277 (the stub is an `external interface Context`, parameters `Context?`). What the call returns when its coroutine is cancelled: net/http gives the **cause** of the context (`Get "…": Timed out waiting for 300 ms`), so the error is a `GoError`; `Scope.bodyPanicked` treats a `GoError` that wraps `context.Canceled`, `context.DeadlineExceeded` or a `CancellationException`, **while the scope's context is cancelled**, as that cancellation (Q278), so a cancelled `launch` does not fail its scope and `withTimeout` still throws its `TimeoutCancellationException`. The opt-in automatic variant (4b) is not built.
- **P-36 (sections 1, 3):** `Nothing` as a result type is **no Go result**, like `Unit` (`TypeMapper.isNoResult`): a function returning `Nothing`, a lambda `suspend CoroutineScope.() -> Nothing` and the `unitTarget` choice (`coroutineScope { …; throw e }` is `rt.CoroutineScopeUnit`, no type argument needed) all use it; a body that ends in a call of a `Nothing` function gets `panic(rt.Unreachable())` (Go does not know it never returns). A Unit-valued branch of `try` / `when` / `if` that is stored is a statement followed by `struct{}{}`, and a `() -> Unit` seen as `() -> Any` returns `struct{}{}` after the call (Q258). A bare trailing `return` of a Unit function body is not written (Q255). The `<Unit>` type-argument workaround of the goldens is gone.
- **P-35 (section 10):** the child's trace shows its own Kotlin frames (golden `coroutine_trace`), the `rt` scope frames and the goroutine boundary are not in it; the debugger hides `ctx` (a parameter `ctx` of type `context.Context`), shows the scope receiver `_this<n>` of a coroutine lambda as `this`, and the step filter treats `rt.RunBlocking*`, `(*Scope).Launch`, `Async*`, `CoroutineScope*`, `SupervisorScope*`, `WithTimeout*`, `WithContext*`, `NewFlow`, `Produce*` as glue for Step Into (continue stepping until the body is entered). e2e `coroutine_fanout` is the plan's M5 story.

- **`SequenceScope` (owner decision 2026-12-25; P-505).** Exception to "`ctx` is the first parameter of every suspend function": a suspend function or function type whose receiver is `SequenceScope<T>` has no `ctx`. The receiver is Go's `yield`, `func(T) bool`, and the function returns a `bool`, false when the consumer has stopped; the caller returns then. A result of its own comes first: `(R, bool)`. `SequenceScope` is `@RestrictsSuspension`, so the block cannot call other suspend functions. Implemented by P-505 (`SequenceScopeLowering`): a function or member with a result returns `(R, bool)`, a function *value* with a result `*rt.Pair[R, bool]`, as every function type with a `Pair` result (P-349); the block written at `sequence { }` itself has no result (`iter.Seq`), a block that is a value goes through `rt.SeqOfBlock`. Research: `docs/research/2026-12-stdlib-audit/adr-sequences.md` A2.

## Decisions (owner, 2026-12-03)

| # | Question | Options | Recommended = Decision (owner 2026-12-03: all recommendations accepted) |
|---|---|---|---|
| 1 | Package and names | (a) `kotlinx.coroutines*` names, written in our stdlib; (b) a `gokotlin.coroutines` package | (a): code and docs are portable, the frontend is happy (spike); the name collision with the real library only matters if a program also depends on it, which cannot work on Go anyway |
| 2 | Is `CancellationException` an `IllegalStateException` (so `catch (e: Exception)` swallows it, as on the JVM)? | (a) as Kotlin; (b) a separate branch under `Throwable` | (a): same bugs, same knowledge; the docs warn; `catch` of it must rethrow |
| 3 | `GlobalScope`, `CoroutineScope(...)` factories, free-standing `Job()` | (a) not provided (structured only); (b) provided | (a): unstructured work is `go { }` already; it keeps the leak-free guarantee |
| 4 | `context.Context` for Go calls | (a) explicit `goContext()` (recommended first); (b) bind emits ctx-taking Go functions as `suspend` with automatic ctx (opt-in, later) | (a) in P-34, (b) only after real programs ask |
| 5 | Dispatchers | (a) `Default`/`IO`/`Unconfined` accepted and ignored, `Main` absent; (b) none declared | (a): ports of existing code compile; the dialect documents "ignored" |
| 6 | `Channel` capacity `UNLIMITED` / `CONFLATED` and variance | (a) diagnostic for both, invariant types; (b) implement them with an rt type (not a Go `chan`) | (a): keeps `Channel<T>` = Go `chan T`; revisit on demand |
| 7 | `Mutex.lock()` | (a) `sync.Mutex`, not cancellable (plan S7.6); (b) channel-based, cancellable | (a) |
| 8 | A failing child of `supervisorScope` | (a) print as uncaught (rt text) and continue; (b) rethrow at scope end | (a): Kotlin default |
| 9 | Test timing | (a) no virtual time, deterministic by synchronisation; (b) an rt test clock | (a) |
| 10 | Order | P-31 (inline `select`) first and alone because it needs no coroutines and closes Q153; the rest in the order P-27..P-35 | as stated |

## Consequences

- One representation rule (`ctx` first) covers functions, lambdas, methods and the future export (S6.6): the exported Go API of a suspend function is natural Go.
- No continuation transform: stack traces and the debugger see real frames, but a coroutine is a goroutine (2 KB stack, not a heap object): hundreds of thousands are fine, millions are not the target, and cancellation of CPU loops needs `isActive` polls.
- The generated code carries one extra parameter and one `select` per suspension primitive: readable, and a plain `func(ctx, …)` is what Go programmers expect.
- Work is large but separable (nine tickets); each lands with golden cases under `-race`.

## Alternatives considered

- **A CPS/state-machine transform** (Kotlin/JVM): rejected by D18; unreadable Go, no gain on goroutines.
- **A `gokotlin.coroutines` package**: no portability; kept as Open decision 1(b).
- **Hiding `ctx` in a goroutine-local**: Go has none; the explicit parameter is the Go idiom and is what the S6.6 export needs anyway.
- **`Channel<T>` replacing `Chan<T>`**: would break the S5-06 users (zero value on closed, no cancellation); two views of one Go type cost nothing.
- **`rt.Scope` on `golang.org/x/sync/errgroup`**: no third party in `rt` (CLAUDE.md); errgroup also cannot hold suppressed failures or the Kotlin supervisor semantics.

## Amendment (P-787, 2026-12-29): the cause of a closed channel

P-30 left the channel of a failing `produce` open, so that a consumer in its scope always sees the cancellation (Q273). A consumer outside of that scope waited for ever, and one of a *cancelled* producer saw a normal end and took a part of the elements for all of them. On the JVM both get the exception of the producer.

- **The channel is always closed**, with the exception of the coroutine when it failed, was cancelled or never started. `close(cause)` and `ChannelResult.exceptionOrNull()` are declared.
- **The cause is kept beside the channel.** `Channel<T>` stays the bare `chan T` (section 6), which has no room for it. `rt` has a table from the address of a channel to the cause (rt/closecause.go), with a weak pointer against a later channel at the same address, and a cleanup that drops the entry when the channel is collected. It is read only by an operation that has found the channel closed, so an open channel costs nothing, and the generated code is unchanged.
- **The order of Q273 holds.** The failure cancels the scope before the channel is closed. A Go `select` takes either when both are ready, so a receiver that finds a cause looks at its context: a cancelled one throws its `CancellationException`. On the JVM a consumer that waits gets the cancellation, and one that is busy when the producer fails gets the exception from its next `receive`; here both get the cancellation, whose cause is the exception.
- **A supervisor scope does not print** the failure of a `produce`, as it does not print that of an `async`: the channel delivers it. It prints it when the block had closed the channel before.

Rejected: a struct around the Go channel (`asGo()` would no longer be the identity, every operation one indirection more); a `chan` of results (an allocation or a larger element for each value); a cancelled context per channel (the consumer has only the channel).

Limit: the raw channel (`asGo()`) shows a close without a cause.

## Amendment (P-823, 2026-12-29): an operation that need not wait completes in a cancelled coroutine

Section 6 made `send` and `receive` one `select` over the channel and `ctx.Done()`. In a cancelled coroutine both cases can be ready, and Go takes one at random. On the JVM an operation that need not wait does not look at the cancellation.

- **The channel first, then the `select`.** `rt.Send`, `Receive`, `ReceiveCatching` and `ChannelIterator.HasNext` try the channel without waiting, and only an operation that would wait enters the `select`. The first step takes one lock instead of two and does not touch `ctx.Done()`, whose lock all coroutines of a scope share: an operation that need not wait takes about 0.35 to 0.7 of the time it took before, one that waits is not slower.
- **The end of the channel** counts as "need not wait" for a receiver, as on the JVM. A `send` to a closed channel throws the `CancellationException` in a cancelled coroutine, also as on the JVM.
- **Q273 holds, for less.** The amendment of P-787 gave the cancellation to every cancelled receiver that finds a cause. Now only the consumer that was cancelled *with the scope of the failed producer* gets it: the entry of the channel keeps the exception that this scope was cancelled with, and the receiver compares it with the one of its own context. After `close(cause)`, and for a consumer that was cancelled for another reason, it is the cause, as on the JVM.

Limits:

- `close()` ends the sends that wait and loses their elements, where Kotlin still delivers them (P-824). Decided by the owner on 2026-12-29: this difference stays and is documented. The other options read a private field of Go's channel or cost 8 to 27 % on a rendezvous; they are in the ticket.
- Two events at the same moment: when the channel is closed and the coroutine is cancelled after it has tried the channel and before it waits, Go's `select` still takes either (16 of 200,000 rounds of a coroutine that closes the channel and fails at once, on 2 threads).
- A consumer *outside* of the scope of the failed producer, in an outer scope that then fails with the same exception, gets the exception, or the cancellation when it is so late that the outer scope is cancelled too. On the JVM it is always the exception. The two scopes cannot be told apart by the exception.
