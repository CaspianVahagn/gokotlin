// gokt-ext-go: context sync sync/atomic time
//
// P-99 (ADR-0039): the Go-native concurrency DSL. A compiler-shipped extension source (ADR-0038): analysed next to the binding stubs of the Go packages above
// when a program imports `gokotlin.concurrent`. It adds to what `kotlin` already has without an import (`go { }`, `defer { }`, `Chan<T>`, `select { }`) and to
// the stubs of `context`, `sync`, `sync/atomic` and `time`: durations, context constructors as extensions of the parent, locks with a block, `group(ctx) { }`,
// and the select cases `onDone`, `onAfter` and `onTick`. Everything is `inline` or a declaration of a Go function (`external`, as the binding stubs write them),
// so it emits no Go of its own.
//
// P-162 (GK-021, GK-030): nothing here may repeat a name of the Go stubs or of another extension that a program star-imports next to it. The root contexts are
// the stub's `go.context.background()` / `todo()` (non-null since P-160), and the durations (`5.seconds`) live only here; `gokotlin.http` uses these.
//
// P-220: `WRONG_MODIFIER_TARGET` as in the binding stubs (ADR-0010): the IDE analyses this file as Kotlin/JVM, where `external class Group` is an error; gokt's own
// analysis (Wasm-style, ADR-0001) accepts it, so the suppression changes nothing in `gokt build`.
@file:Suppress("WRONG_MODIFIER_TARGET", "NOTHING_TO_INLINE", "NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED", "NON_MEMBER_FUNCTION_NO_BODY")

package gokotlin.concurrent

import go.context.CancelFunc
import go.context.Context
import go.sync.Mutex
import go.sync.Once
import go.sync.RWMutex
import go.time.Duration
import go.time.Ticker
import gokotlin.GoName

// ---- durations (`2.seconds` is `2 * time.Second`), the one declaration for every extension (P-162: `gokotlin.http` has none of its own)

inline val Int.nanoseconds: Duration get() = go.time.Nanosecond * this
inline val Int.microseconds: Duration get() = go.time.Microsecond * this
inline val Int.milliseconds: Duration get() = go.time.Millisecond * this
inline val Int.seconds: Duration get() = go.time.Second * this
inline val Int.minutes: Duration get() = go.time.Minute * this
inline val Int.hours: Duration get() = go.time.Hour * this
inline val Int.days: Duration get() = go.time.Hour * (24 * this)
inline val Long.nanoseconds: Duration get() = go.time.Nanosecond * this
inline val Long.microseconds: Duration get() = go.time.Microsecond * this
inline val Long.milliseconds: Duration get() = go.time.Millisecond * this
inline val Long.seconds: Duration get() = go.time.Second * this
inline val Long.minutes: Duration get() = go.time.Minute * this
inline val Long.hours: Duration get() = go.time.Hour * this
inline val Long.days: Duration get() = go.time.Hour * (24L * this)

// P-541: a `Double` rounds to whole nanoseconds as in `kotlin.time`, NaN throws; what a Go `Duration` cannot hold (about 292 years, infinity) is its largest value
inline val Double.nanoseconds: Duration get() = durationOf(this, go.time.Nanosecond)
inline val Double.microseconds: Duration get() = durationOf(this, go.time.Microsecond)
inline val Double.milliseconds: Duration get() = durationOf(this, go.time.Millisecond)
inline val Double.seconds: Duration get() = durationOf(this, go.time.Second)
inline val Double.minutes: Duration get() = durationOf(this, go.time.Minute)
inline val Double.hours: Duration get() = durationOf(this, go.time.Hour)
inline val Double.days: Duration get() = durationOf(this, go.time.Hour * 24)

/** `rt.DurationOf(x, unit)`: `x` times `unit`. */
@GoName(name = "DurationOf", pkg = "github.com/CaspianVahagn/gokotlin/rt", results = 1)
@PublishedApi
internal external fun durationOf(value: Double, unit: Duration): Duration

// ---- context: the constructors as extensions of the parent. The root context is the stub's `go.context.background()` (or `todo()`), non-null since P-160;
// this package declares no `background()` of its own (P-162), so `import go.context.*` next to `import gokotlin.concurrent.*` is not ambiguous.

@GoName(name = "WithCancel", pkg = "context", results = 2)
external fun contextWithCancel(parent: Context): Pair<Context, CancelFunc>

@GoName(name = "WithTimeout", pkg = "context", results = 2)
external fun contextWithTimeout(parent: Context, timeout: Duration): Pair<Context, CancelFunc>

@GoName(name = "WithDeadline", pkg = "context", results = 2, params = ",val")
external fun contextWithDeadline(parent: Context, deadline: go.time.Time): Pair<Context, CancelFunc>

@GoName(name = "WithValue", pkg = "context", results = 1)
external fun contextWithValue(parent: Context, key: Any?, value: Any?): Context

/** `ctx, cancel := context.WithCancel(parent)`: `val (ctx, cancel) = parent.withCancel()`; call `cancel` (usually `defer { cancel() }`). */
inline fun Context.withCancel(): Pair<Context, CancelFunc> = contextWithCancel(this)

/** `ctx, cancel := context.WithTimeout(parent, d)`. */
inline fun Context.withTimeout(timeout: Duration): Pair<Context, CancelFunc> = contextWithTimeout(this, timeout)

/** `ctx, cancel := context.WithDeadline(parent, t)`. */
inline fun Context.withDeadline(deadline: go.time.Time): Pair<Context, CancelFunc> = contextWithDeadline(this, deadline)

/** `context.WithValue(parent, key, value)`. */
inline fun Context.withValue(key: Any?, value: Any?): Context = contextWithValue(this, key, value)

// ---- locks

/** `mu.Lock()`, then [block], then `mu.Unlock()` on every way out (also a thrown exception). */
inline fun <T> Mutex.withLock(block: () -> T): T {
    lock()
    return try {
        block()
    } finally {
        unlock()
    }
}

/** The write lock of a `sync.RWMutex`: `Lock()` ... `Unlock()`. */
inline fun <T> RWMutex.withLock(block: () -> T): T {
    lock()
    return try {
        block()
    } finally {
        unlock()
    }
}

/** The read lock of a `sync.RWMutex`: `RLock()` ... `RUnlock()`. */
inline fun <T> RWMutex.withRLock(block: () -> T): T {
    rLock()
    return try {
        block()
    } finally {
        rUnlock()
    }
}

/** `once.Do(f)`: [block] runs the first time only, however many goroutines call it. */
inline fun Once.doOnce(noinline block: () -> Unit) = `do`(block)

// ---- atomics: the types of package sync/atomic under shorter names

typealias AtomicLong = go.sync.atomic.Int64
typealias AtomicBoolean = go.sync.atomic.Bool
typealias AtomicRef<T> = go.sync.atomic.Pointer<T>

/** `AtomicLong(5)` as in `java.util.concurrent.atomic`: the zero value, then `Store`. The value is held by pointer, so it is never copied (NG-013). */
inline fun AtomicLong(initial: Long): AtomicLong {
    val atomic = AtomicLong()
    atomic.store(initial)
    return atomic
}

/** `AtomicBoolean(true)`: the zero value, then `Store`. */
inline fun AtomicBoolean(initial: Boolean): AtomicBoolean {
    val atomic = AtomicBoolean()
    atomic.store(initial)
    return atomic
}

// ---- ticker

/** `time.NewTicker(period)`: stop it with `defer { ticker.stop() }`, wait for it with `onTick(ticker)` in a `select`. */
@GoName(name = "NewTicker", pkg = "time", results = 1)
external fun ticker(period: Duration): Ticker

// ---- group

/**
 * A goroutine group (`rt.Group`, ADR-0039): the semantics of errgroup for Kotlin exceptions. [go] starts a goroutine of the group, the first exception
 * (also a Go error that a call threw as a `GoError`) cancels [context] and is thrown again by the end of `group { }`.
 */
@GoName(name = "Group", pkg = "github.com/CaspianVahagn/gokotlin/rt")
external class Group {
    /** `g.Go(func() { ... })`: a goroutine of the group; an exception that it does not catch is the failure of the group. */
    @GoName(name = "Go", recv = "pointer")
    fun go(block: () -> Unit)

    /** The context of the group: cancelled by the first failure, when the group ends, or when its parent is. Hand it to the calls of the goroutines. */
    @GoName(name = "Context", recv = "pointer", results = 1)
    fun context(): Context

    @GoName(name = "Wait", recv = "pointer")
    fun wait()

    /** The end of a group that its block left by a panic (before [wait]): cancels the context and waits for the goroutines (P-357). */
    @GoName(name = "Release", recv = "pointer")
    fun release()
}

@GoName(name = "NewGroup", pkg = "github.com/CaspianVahagn/gokotlin/rt", results = 1)
external fun newGroup(parent: Context): Group

/**
 * `group(ctx) { gctx -> go { ... } }`: runs the block, whose `go { }` starts goroutines of the group, then waits for all of them. The first goroutine that fails
 * cancels `gctx` (the other goroutines see it in the Go libraries they call and in `onDone(gctx)`) and its exception is thrown after the wait.
 */
inline fun group(ctx: Context, block: Group.(Context) -> Unit) {
    val g = newGroup(ctx)
    try {
        val gctx = g.context()
        g.block(gctx)
        g.wait()
    } finally {
        // P-357: a block that panics before wait does not leave the group registered with ctx
        g.release()
    }
}

/** `group(background()) { }`: structured joining and the first failure, without a context of the caller. */
inline fun group(block: Group.() -> Unit) {
    val g = newGroup(go.context.background())
    try {
        g.block()
        g.wait()
    } finally {
        g.release()
    }
}

// ---- select cases: read by the compiler like the members of SelectScope (the Go `case <-ctx.Done():`, `case <-time.After(d):`, `case <-ticker.C:`)

/** `case <-ctx.Done():`: [block] runs when [ctx] is cancelled or its deadline passed. Without a body, like the members of `SelectScope`: the compiler reads the call in place. */
inline fun <R> SelectScope<R>.onDone(ctx: Context, block: () -> R): Unit

/** `case <-time.After(d):`: [block] runs when [d] has passed. */
inline fun <R> SelectScope<R>.onAfter(d: Duration, block: () -> R): Unit

/** `case <-ticker.C:`: [block] runs at every tick of [ticker]. */
inline fun <R> SelectScope<R>.onTick(ticker: Ticker, block: () -> R): Unit

// ---- bridge into suspend code (P-100)

/**
 * Calls the suspend [block] with [ctx] as the Go context of the suspend calls in it (`api.FetchUser(gctx, id)`), so that the deadline and the first-failure
 * cancellation of a `group` reach the suspend code and its exceptions reach the group. The scope-less bridge: no coroutine scope is started (write
 * `coroutineScope { }` in the block for `launch` / `async`). The opposite direction of `goContext()`.
 */
inline fun <T> runSuspending(ctx: Context, noinline block: suspend () -> T): T = gokotlin.internal.callSuspending(ctx, block)
