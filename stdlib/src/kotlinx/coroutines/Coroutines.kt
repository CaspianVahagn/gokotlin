@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlinx.coroutines

import gokotlin.internal.GoIntrinsic

// Coroutines on goroutines (ADR-0029, P-27). A `suspend` function is a Go function with `ctx context.Context` first (TypeMapper, IrToGo); there is no
// state machine and no `Continuation`. The names are those of the kotlinx.coroutines library, written here in Kotlin with calls into `rt`.
// P-28: the structured builders (`coroutineScope`, `launch`, `async`, `supervisorScope`), `Job`, `Deferred` and the cancellation exceptions. Cancellation
// (`delay`, timeouts, P-29) is below, channels and `Flow` with P-30 to P-33. A suspending intrinsic passes the `ctx` of the calling suspend function: the
// template names it, `ctx` is reserved in the generated Go (GoNames).

/**
 * The scope of a coroutine: the Go `*rt.Scope` (TypeMapper, as `Lazy` is a `*rt.Lazy`). The receiver of the blocks of [runBlocking], [coroutineScope],
 * [supervisorScope], [launch] and [async]: it is the node of the tree of coroutines, so a coroutine launched in it is a child that the scope waits for.
 */
public interface CoroutineScope

/**
 * Runs [block] on the calling goroutine in a new root scope and returns its result when the block has returned and every coroutine launched in it has
 * ended: `rt.RunBlocking(func(ctx context.Context, this *rt.Scope) T { … })`. The bridge from non-suspend code to `suspend` functions, and what
 * `suspend fun main` is as well (`rt.RunMain`). The first failure of the block or of a child is thrown here (the same object).
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.RunBlocking(\$0)", unitTarget = "`github.com/CaspianVahagn/gokotlin/rt`.RunBlockingUnit(\$0)")
public fun <T> runBlocking(block: suspend CoroutineScope.() -> T): T

/**
 * Runs [block] in a new scope that is a child of the calling coroutine and returns when the block and every coroutine launched in it have ended: the
 * block's result. The first failure (of the block or a child) cancels the scope, so that the other children stop at their next suspension point, and
 * is thrown here, the same object; later failures are in its `suppressed`. A [CancellationException] of a cancelled child is no failure.
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CoroutineScope(ctx, \$0)", unitTarget = "`github.com/CaspianVahagn/gokotlin/rt`.CoroutineScopeUnit(ctx, \$0)")
public suspend fun <R> coroutineScope(block: suspend CoroutineScope.() -> R): R

/**
 * Like [coroutineScope], but the failure of a child does not cancel the scope or the other children: a failing [launch] is printed as an uncaught
 * exception (`Exception in thread "main" …` on the standard error) and the rest goes on; a failing [async] throws at its [Deferred.await].
 * An exception of the block itself fails the scope as usual.
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.SupervisorScope(ctx, \$0)", unitTarget = "`github.com/CaspianVahagn/gokotlin/rt`.SupervisorScopeUnit(ctx, \$0)")
public suspend fun <R> supervisorScope(block: suspend CoroutineScope.() -> R): R

/**
 * A coroutine started by [launch] or [async], the Go interface `rt.Job` (nil is null). It cannot be implemented. A [Deferred] is a Job.
 */
public interface Job {
    /** `isActive`: started, not completed and not cancelled. */
    @get:GoIntrinsic("\$0.IsActive()")
    public val isActive: Boolean

    /** `isCompleted`: the coroutine and its children have ended, however (normally, failed or cancelled). */
    @get:GoIntrinsic("\$0.IsCompleted()")
    public val isCompleted: Boolean

    /** `isCancelled`: cancelled or failed; true while its children still unwind, false after a normal completion. */
    @get:GoIntrinsic("\$0.IsCancelled()")
    public val isCancelled: Boolean

    /** Waits for the coroutine and its children to end. It does not throw the coroutine's failure (its scope does); it throws a [CancellationException] when the caller is cancelled first. */
    @GoIntrinsic("\$0.Join(ctx)")
    public suspend fun join()

    /** Cancels the coroutine and its children with a [CancellationException]: they stop at their next suspension point. Cancelling a child does not cancel its parent. */
    @GoIntrinsic("\$0.Cancel()")
    public fun cancel()

    /** [cancel] and then [join]. */
    @GoIntrinsic("\$0.CancelAndJoin(ctx)")
    public suspend fun cancelAndJoin()
}

/** A [Job] with a result, `*rt.Deferred[T]`. */
public interface Deferred<out T> : Job {
    /**
     * The result, waiting for it. When the coroutine failed it throws that exception (the same object), when it was cancelled a [CancellationException].
     * In a [coroutineScope] a failed `async` has failed the scope as well, also when the exception is caught here.
     */
    @GoIntrinsic("\$0.Await(ctx)")
    public suspend fun await(): T
}

/**
 * Starts [block] as a child coroutine of this scope on a new goroutine and returns its [Job] at once; the scope does not end before the child has.
 * A failure of the child fails the scope (except in a [supervisorScope]). A scope that is cancelled already does not start it.
 */
@GoIntrinsic("\$0.Launch(\$1)")
public fun CoroutineScope.launch(block: suspend CoroutineScope.() -> Unit): Job

/** Like [launch], with a result: [Deferred.await] waits for it. The failure of the block also fails the scope, but is thrown by `await` as well. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Async(\$0, \$1)", unitTarget = "`github.com/CaspianVahagn/gokotlin/rt`.AsyncUnit(\$0, \$1)")
public fun <T> CoroutineScope.async(block: suspend CoroutineScope.() -> T): Deferred<T>

/** `awaitAll(d1, d2)`: the results in the order of the arguments; the first failure is thrown. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.AwaitAll(ctx, \$0)")
public suspend fun <T> awaitAll(vararg deferreds: Deferred<T>): List<T>

/** `list.awaitAll()`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.AwaitAllList(ctx, \$0)")
public suspend fun <T> Collection<Deferred<T>>.awaitAll(): List<T>

/** `joinAll(j1, j2)`, `joinAll(*jobs)`: [Job.join] of each. An `Array<Deferred<T>>` is spread as a copy (a Go slice of `Deferred` is no `[]Job`), or use `jobs.toList().joinAll()`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.JoinAll(ctx, \$0)")
public suspend fun joinAll(vararg jobs: Job)

/** `jobs.joinAll()`, also of a `List<Deferred<T>>` (P-135, Q259). */
public suspend inline fun Collection<Job>.joinAll() {
    for (j in this) j.join()
}

/**
 * Suspends until the coroutine is cancelled and then throws the [CancellationException]; it never returns normally. What a child that has nothing to do
 * until its scope ends does (and the building block of the tests of cancellation).
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.AwaitCancellation(ctx)")
public suspend fun awaitCancellation(): Nothing

/**
 * The exception of a cancelled coroutine, as on the JVM an [IllegalStateException]: `catch (e: Exception)` catches it, which is the well-known trap (a
 * `catch` that is not meant to end the coroutine must rethrow it). It is thrown by the suspension points of a cancelled coroutine ([join], [await], ...). The
 * scopes do not count it as a failure.
 */
public open class CancellationException : IllegalStateException {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewCancellationException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewCancellationException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewCancellationException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewCancellationExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

/** The [CancellationException] of a timeout (`withTimeout`, P-29). Only the class is declared here. */
public open class TimeoutCancellationException : CancellationException {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewTimeoutCancellationException(nil, nil)")
    public constructor() : super()

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewTimeoutCancellationException(\$0, nil)")
    public constructor(message: String?) : super(message)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewTimeoutCancellationException(\$0, \$1)")
    public constructor(message: String?, cause: Throwable?) : super(message, cause)

    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewTimeoutCancellationExceptionCause(\$0)")
    public constructor(cause: Throwable?) : super(cause)
}

// ------------------------------------------------------------ cancellation, time (P-29, ADR-0029 section 4)

/**
 * The context of a coroutine: the Go `context.Context` (TypeMapper). Only what the dialect uses is declared: [Dispatchers], [NonCancellable],
 * [CoroutineScope.coroutineContext], [currentCoroutineContext], [ensureActive] and [isActive]; there are no elements, no `+`, no `CoroutineName`.
 */
public interface CoroutineContext

/** The dispatchers are accepted and ignored: every coroutine is a goroutine and the Go scheduler decides (ADR-0029 section 5). */
public interface CoroutineDispatcher : CoroutineContext

/** `Dispatchers.Default`, `.IO` and `.Unconfined`: accepted by [launch], [async] and [withContext] and ignored. There is no `Main`. */
public object Dispatchers {
    @get:GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.DispatchersDefault")
    public val Default: CoroutineDispatcher

    @get:GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.DispatchersIO")
    public val IO: CoroutineDispatcher

    @get:GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.DispatchersUnconfined")
    public val Unconfined: CoroutineDispatcher
}

/**
 * `withContext(NonCancellable) { … }` runs its block with a context that the cancellation of the caller does not reach: a `finally` of a cancelled coroutine
 * can suspend (clean up with [delay], a channel, ...) there. Read as a value it is `rt.NonCancellable` (IrToGo).
 */
public object NonCancellable : CoroutineContext

/** Like [launch], with a context that is ignored (a [Dispatchers] constant, [NonCancellable]). */
@GoIntrinsic("\$0.Launch(\$2)")
public fun CoroutineScope.launch(context: CoroutineContext, block: suspend CoroutineScope.() -> Unit): Job

/** Like [async], with a context that is ignored. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Async(\$0, \$2)", unitTarget = "`github.com/CaspianVahagn/gokotlin/rt`.AsyncUnit(\$0, \$2)")
public fun <T> CoroutineScope.async(context: CoroutineContext, block: suspend CoroutineScope.() -> T): Deferred<T>

/**
 * Runs [block] in a scope like [coroutineScope]. A dispatcher is ignored; [NonCancellable] runs the block with a context that is not cancelled when the
 * caller is, so that a `finally` can still suspend.
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.WithContext(ctx, \$0, \$1)", unitTarget = "`github.com/CaspianVahagn/gokotlin/rt`.WithContextUnit(ctx, \$0, \$1)")
public suspend fun <T> withContext(context: CoroutineContext, block: suspend CoroutineScope.() -> T): T

/** The context of the calling coroutine: the `ctx` of the Go function. */
@GoIntrinsic("ctx")
public suspend fun currentCoroutineContext(): CoroutineContext

/** The context of this scope's coroutine. */
@get:GoIntrinsic("\$0.Context()")
public val CoroutineScope.coroutineContext: CoroutineContext
    get() = throw NotImplementedError("intrinsic")

/**
 * `isActive`: false once the coroutine is cancelled (by [Job.cancel], a failing sibling, a timeout or its parent). Cancellation is cooperative: a loop that
 * does not suspend only stops if it looks at this, as Go cannot interrupt it.
 */
@get:GoIntrinsic("\$0.IsActive()")
public val CoroutineScope.isActive: Boolean
    get() = throw NotImplementedError("intrinsic")

/** `isActive` of a context, e.g. of [currentCoroutineContext]. */
@get:GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.IsActive(\$0)")
public val CoroutineContext.isActive: Boolean
    get() = throw NotImplementedError("intrinsic")

/** Throws the [CancellationException] when the coroutine is cancelled; returns otherwise. */
@GoIntrinsic("\$0.EnsureActive()")
public fun CoroutineScope.ensureActive(): Unit

/** [ensureActive] of a context: `currentCoroutineContext().ensureActive()`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.EnsureActive(\$0)")
public fun CoroutineContext.ensureActive(): Unit

/** Suspends for [timeMillis] milliseconds, or throws a [CancellationException] when the coroutine is cancelled first. The timer is stopped either way. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Delay(ctx, \$0)")
public suspend fun delay(timeMillis: Long)

/** A suspension point that lets other goroutines run; it throws when the coroutine is cancelled. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Yield(ctx)")
public suspend fun yield()

/**
 * Runs [block] like [coroutineScope] and throws a [TimeoutCancellationException] when it has not ended after [timeMillis] milliseconds: the block is
 * cancelled, so it ends at its next suspension point. A timeout of this scope cancels nothing outside of it.
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.WithTimeout(ctx, \$0, \$1)", unitTarget = "`github.com/CaspianVahagn/gokotlin/rt`.WithTimeoutUnit(ctx, \$0, \$1)")
public suspend fun <T> withTimeout(timeMillis: Long, block: suspend CoroutineScope.() -> T): T

/** Like [withTimeout], but the result is null when the timeout came first. */
public suspend inline fun <T> withTimeoutOrNull(timeMillis: Long, noinline block: suspend CoroutineScope.() -> T): T? {
    val r = withTimeoutPair(timeMillis, block)
    return if (r.second) r.first else null
}

/** The result and whether the block ended in time (the zero value and false otherwise): the one call of the inline [withTimeoutOrNull]. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.WithTimeoutPair(ctx, \$0, \$1)", unitTarget = "`github.com/CaspianVahagn/gokotlin/rt`.WithTimeoutPairUnit(ctx, \$0, \$1)")
public suspend fun <T> withTimeoutPair(timeMillis: Long, block: suspend CoroutineScope.() -> T): Pair<T, Boolean>

// ------------------------------------------------------------ the context in Go library calls (P-34, ADR-0029 section 4, Open decision 4a)

/**
 * The context of the calling coroutine as the Go `context.Context` that a Go function takes, so that a blocking Go call (HTTP, a database) is cancelled with
 * the coroutine: `http.newRequestWithContext(goContext(), "GET", url, null)`. The type [C] is the one the value goes to, the bound stub's `go.context.Context`;
 * it is the same Go value as [currentCoroutineContext], not a copy. Only the explicit call passes it, a Go function is never given the context by itself.
 */
@GoIntrinsic("ctx")
public suspend fun <C> goContext(): C

/** The Go `context.Context` of this context (the type is the one the value goes to, see [goContext]): `coroutineContext.asGo()`, `currentCoroutineContext().asGo()`. */
@GoIntrinsic("\$0")
public fun <C> CoroutineContext.asGo(): C
