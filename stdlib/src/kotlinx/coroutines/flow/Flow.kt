@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlinx.coroutines.flow

import gokotlin.internal.GoIntrinsic
import kotlinx.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// A minimal cold Flow (ADR-0029 section 9, P-33). `Flow<T>` is the Go function `rt.Flow[T]` = `func(ctx, emit func(ctx, T))` (TypeMapper), a `FlowCollector<T>`
// is the `emit` function, `flow { }` makes the flow and `collect { }` calls it. The operators are inline functions that make a new flow around the upstream
// one, so the lambdas of the program are the bodies of plain Go closures. Nothing runs before `collect`, and every `collect` runs the body again.
//
// Both interfaces are invariant (a Go function type is). There are no `SharedFlow`, `StateFlow`, `channelFlow`, `buffer`, `conflate`, `combine`, `zip`,
// `catch`, `retry` and no collector objects (`object : FlowCollector<T>`): the operators of this file are the subset.

/** A cold asynchronous stream of values: the Go function `rt.Flow[T]`. Nothing runs until it is collected. */
public interface Flow<T>

/** The `this` of the block of [flow]: the `emit` function of the collector. */
public interface FlowCollector<T> {
    /** Hands [value] to the collector and waits until it has dealt with it. An exception of the collector comes out of this call, in the flow's body. */
    @GoIntrinsic("\$0(ctx, \$1)")
    public suspend fun emit(value: T)
}

/**
 * A flow whose values are what [block] emits. The block runs once for every `collect`, on the collecting coroutine; `emit` throws the
 * [kotlinx.coroutines.CancellationException] when that coroutine is cancelled.
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewFlow(\$0)")
public fun <T> flow(block: suspend FlowCollector<T>.() -> Unit): Flow<T>

/**
 * P-710: [block] with an `emit` that remembers an exception it has thrown and refuses every later element (`Flow exception transparency is violated`). The compiler puts it around the
 * body of a flow that may emit after it has caught one, and around no other: it costs a `defer` for each element.
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CheckedEmit(\$0)")
@PublishedApi
internal fun <T> checkedEmit(block: suspend FlowCollector<T>.() -> Unit): suspend FlowCollector<T>.() -> Unit

/** Runs the flow, calling [action] with each value; returns when the flow is done. An exception of [action] goes out of the `emit` that handed over the value. */
@GoIntrinsic("\$0(ctx, \$1)")
public suspend fun <T> Flow<T>.collect(action: suspend (T) -> Unit)

/** Runs the flow for its effects (`onEach { } .collect()`). */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.FlowCollect(ctx, \$0)")
public suspend fun <T> Flow<T>.collect()

// ------------------------------------------------------------ operators: a new flow around the upstream one

/** The values of this flow transformed by [transform]. */
public inline fun <T, R> Flow<T>.map(crossinline transform: suspend (T) -> R): Flow<R> = flow {
    collect { value -> emit(transform(value)) }
}

/** The values for which [predicate] is true. */
public inline fun <T> Flow<T>.filter(crossinline predicate: suspend (T) -> Boolean): Flow<T> = flow {
    collect { value -> if (predicate(value)) emit(value) }
}

/** The same values; [action] is called with each before it is passed on. */
public inline fun <T> Flow<T>.onEach(crossinline action: suspend (T) -> Unit): Flow<T> = flow {
    collect { value ->
        action(value)
        emit(value)
    }
}

/** Each value is given to [transform], which may emit any number of values of the new flow (it has the new flow's `emit`). */
public inline fun <T, R> Flow<T>.transform(crossinline transform: suspend FlowCollector<R>.(value: T) -> Unit): Flow<R> = flow {
    collect { value -> transform(value) }
}

/** All values but the first [count]. Throws [IllegalArgumentException] for a negative count. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.FlowDrop(\$0, \$1)")
public fun <T> Flow<T>.drop(count: Int): Flow<T>

/**
 * The first [count] values. After the last one the upstream is stopped (an internal panic that only this operator recovers, Kotlin's AbortFlowException):
 * the `finally` blocks of the upstream's body run, the body does not go on. Throws [IllegalArgumentException] for a count that is not positive.
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.FlowTake(\$0, \$1)")
public fun <T> Flow<T>.take(count: Int): Flow<T>

/** The flow itself: there are no dispatchers (ADR-0029 section 5), so there is nothing to change. */
public inline fun <T> Flow<T>.flowOn(context: CoroutineContext): Flow<T> = this

// ------------------------------------------------------------ terminal operators

/** The values in a list. */
public suspend inline fun <T> Flow<T>.toList(): List<T> {
    val result = mutableListOf<T>()
    collect { value -> result.add(value) }
    return result
}

/** The number of values. */
public suspend inline fun <T> Flow<T>.count(): Int {
    var n = 0
    collect { n++ }
    return n
}

/** The first value; the upstream is stopped after it. Throws [NoSuchElementException] for an empty flow. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.FlowFirst(ctx, \$0)")
public suspend fun <T> Flow<T>.first(): T

/** Starts collecting the flow in a new child coroutine of [scope] and returns its [Job]. */
public inline fun <T> Flow<T>.launchIn(scope: CoroutineScope): Job = scope.launch { collect() }

/** The values of the list as a flow: each `collect` walks it again. */
public inline fun <T> List<T>.asFlow(): Flow<T> = flow {
    for (value in this@asFlow) emit(value)
}
