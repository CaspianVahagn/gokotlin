@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlinx.coroutines.channels

import gokotlin.internal.GoIntrinsic
import kotlinx.coroutines.CoroutineScope

// Channels with the semantics of kotlinx.coroutines on Go channels (ADR-0029 section 6, P-30). `Channel<E>` is the Go `chan E`, `SendChannel<E>` is `chan<- E`
// and `ReceiveChannel<E>` is `<-chan E` (TypeMapper): the same Go values as the raw `Chan` / `SendChan` / `RecvChan` of package `kotlin` (S5-06), so `asGo()` and
// `asChannel()` are the identity. What differs is the behaviour of the operations: they are suspend functions that wake up when the coroutine is cancelled,
// and a closed channel is an exception, not a zero value.
//
// The three interfaces are invariant (Q154): a Go channel cannot be copied, so `Channel<Dog>` is not a `ReceiveChannel<Animal>`. `UNLIMITED` and `CONFLATED`
// are errors, `cancel`, `isClosedForSend` and the broadcast channels are not declared (a Go channel has no such mode). The cause of `close(cause)` and of a failed
// `produce` is kept beside the Go channel (rt/closecause.go, P-787): the raw channel does not see it. There is no `is` / `as` to
// a channel type (a Go type assertion cannot tell the direction).

/** The sending end of a channel: the Go `chan<- E`. */
public interface SendChannel<E> {
    /**
     * Sends [element], waiting until a receiver takes it or the buffer has room. Throws a [kotlinx.coroutines.CancellationException] when it has to wait and
     * the coroutine is cancelled (a blocked sender unwinds with its scope). When the channel is closed it throws the cause of the close, or a
     * [ClosedSendChannelException] when there is none.
     */
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Send(ctx, \$0, \$1)")
    public suspend fun send(element: E)

    /** Sends [element] if that does not have to wait: the result is a success, a failure (no room) or closed. */
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.TrySend(\$0, \$1)")
    public fun trySend(element: E): ChannelResult<Unit>

    /** Closes the channel: receivers get the buffered elements, then [ClosedReceiveChannelException]. True, or false when it was closed already. */
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CloseChannel(\$0)")
    @kotlin.internal.LowPriorityInOverloadResolution // `val f = ch::close` is a (Throwable?) -> Boolean, as in Kotlin
    public fun close(): Boolean

    /**
     * Closes the channel because of [cause]: receivers get the buffered elements, then that very exception. Null is the same as [close] without an argument.
     * True, or false when the channel was closed already (then nothing changes).
     */
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.CloseChannelWith(\$0, \$1)")
    public fun close(cause: Throwable?): Boolean
}

/** The receiving end of a channel: the Go `<-chan E`. */
public interface ReceiveChannel<E> {
    /**
     * Receives the next element, waiting for one. Throws a [kotlinx.coroutines.CancellationException] when it has to wait and the coroutine is cancelled. When
     * the channel is closed and drained it throws the cause of the close, or a [ClosedReceiveChannelException] when there is none.
     */
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Receive(ctx, \$0)")
    public suspend fun receive(): E

    /** Like [receive], but a closed channel is a closed [ChannelResult], not an exception ([ChannelResult.exceptionOrNull] is the cause). */
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.ReceiveCatching(ctx, \$0)")
    public suspend fun receiveCatching(): ChannelResult<E>

    /** Receives an element if there is one at once: the result is a success, a failure (nothing yet) or closed. */
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.TryReceive(\$0)")
    public fun tryReceive(): ChannelResult<E>

    /** `for (x in channel)`: receives until the channel is closed and drained, then throws the cause of the close if there is one; a cancellable loop. */
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewChannelIterator(\$0)")
    public operator fun iterator(): ChannelIterator<E>
}

/** The iterator of a `for` loop over a [ReceiveChannel]: the Go `*rt.ChannelIterator[E]`. */
public interface ChannelIterator<E> {
    /** Waits for the next element: false when the channel is closed and drained; throws the cause when it was closed with one. */
    @GoIntrinsic("\$0.HasNext(ctx)")
    public suspend operator fun hasNext(): Boolean

    /** The element that [hasNext] has found. */
    @GoIntrinsic("\$0.Next()")
    public operator fun next(): E
}

/**
 * A channel: the Go `chan E`. Make one with `Channel<E>()` (rendezvous: a send waits for the receiver) or `Channel<E>(n)` (a buffer of `n` elements).
 * Invariant: `Channel<Dog>` is not a `ReceiveChannel<Animal>`.
 */
public interface Channel<E> : SendChannel<E>, ReceiveChannel<E> {
    public companion object {
        /** Capacity 0: a send waits for a receiver. */
        public const val RENDEZVOUS: Int = 0

        /** The default buffer: 64 elements. */
        public const val BUFFERED: Int = 64

        @Deprecated("Channel.UNLIMITED is not supported: a Go channel has a fixed buffer (ADR-0029 section 6). Use a buffer size.", level = DeprecationLevel.ERROR)
        public const val UNLIMITED: Int = Int.MAX_VALUE

        @Deprecated("Channel.CONFLATED is not supported: a Go channel has no conflating mode (ADR-0029 section 6). Use a buffer size.", level = DeprecationLevel.ERROR)
        public const val CONFLATED: Int = -1
    }
}

/** A rendezvous channel, `make(chan E)`. */
@GoIntrinsic("make(\$R)")
public fun <E> Channel(): Channel<E>

/** A channel with a buffer of [capacity] elements, `make(chan E, capacity)` ([Channel.RENDEZVOUS] is 0, [Channel.BUFFERED] 64). */
@GoIntrinsic("make(\$R, \$0)")
public fun <E> Channel(capacity: Int): Channel<E>

/**
 * What `receiveCatching`, `trySend` and `tryReceive` give: a success with a value, a failure (nothing to receive, no room to send) or closed. The Go struct
 * `rt.ChannelResult[E]`, used through a pointer like [Result].
 */
public class ChannelResult<out E> private constructor() {
    /** True for a success. */
    @get:GoIntrinsic("!\$0.IsFailure()")
    public val isSuccess: Boolean

    /** True when the operation did not succeed (nothing available, or closed). */
    @get:GoIntrinsic("\$0.IsFailure()")
    public val isFailure: Boolean

    /** True when the channel is closed. */
    @get:GoIntrinsic("\$0.IsClosed()")
    public val isClosed: Boolean

    /**
     * The exception of a closed channel: the cause of its close; for `trySend` on a channel closed without a cause a [ClosedSendChannelException]. Null for
     * everything else.
     */
    @GoIntrinsic("\$0.ExceptionOrNull()")
    public fun exceptionOrNull(): Throwable?

    /** The value of a success (the zero value of anything else). Not in Kotlin's API: the inline extensions below read it. */
    @get:GoIntrinsic("\$0.Value()")
    public val value: E

    /** Throws what `getOrThrow` throws for a failed result. Not in Kotlin's API: the inline extension below calls it. */
    @GoIntrinsic("\$0.ThrowFailure()")
    public fun throwFailure(): Nothing

    /** `Value(5)`, `Value(Failed)`, or `Closed(null)` with the cause of the close (P-825). */
    @GoIntrinsic("\$0.String()")
    public override fun toString(): String

    /** Two equal values, two failures, or two closed results with equal causes (P-861), as of Kotlin's value class. */
    @GoIntrinsic("\$0.Equals(\$1)")
    public override fun equals(other: Any?): Boolean

    @GoIntrinsic("\$0.HashCode()")
    public override fun hashCode(): Int
}

/** The value of a success, null otherwise. */
public inline fun <E> ChannelResult<E>.getOrNull(): E? = if (isSuccess) value else null

/**
 * The value of a success. Throws [ChannelResult.exceptionOrNull] when there is one, and an [IllegalStateException] for a failure and for a channel that is
 * closed without a cause (P-825).
 */
public inline fun <E> ChannelResult<E>.getOrThrow(): E {
    if (isFailure) throwFailure()
    return value
}

/** `receive()` on a channel that is closed and drained. A [NoSuchElementException], as in Kotlin. */
public class ClosedReceiveChannelException : NoSuchElementException {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewClosedReceiveChannelException(\$0)")
    public constructor(message: String?) : super(message)
}

/** `send` to a channel that is closed. An [IllegalStateException], as in Kotlin. */
public class ClosedSendChannelException : IllegalStateException {
    @GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.NewClosedSendChannelException(\$0)")
    public constructor(message: String?) : super(message)
}

/**
 * The `this` of the block of [produce]: the scope of the producing coroutine and the sending end of its channel. The Go `*rt.ProducerScope[E]`, which embeds
 * the `*rt.Scope` (so `launch`, `isActive` and the rest of a [CoroutineScope] work in the block).
 */
public interface ProducerScope<E> : CoroutineScope, SendChannel<E> {
    /** The channel that the block sends to. */
    @get:GoIntrinsic("\$0.Ch")
    public val channel: SendChannel<E>

    @GoIntrinsic("\$0.Send(ctx, \$1)")
    override suspend fun send(element: E)

    @GoIntrinsic("\$0.TrySend(\$1)")
    override fun trySend(element: E): ChannelResult<Unit>

    @GoIntrinsic("\$0.Close()")
    @kotlin.internal.LowPriorityInOverloadResolution
    override fun close(): Boolean

    @GoIntrinsic("\$0.CloseWith(\$1)")
    override fun close(cause: Throwable?): Boolean
}

/**
 * Starts [block] as a child coroutine of this scope, which sends to the channel that is returned (rendezvous: the producer waits for the consumer). The
 * channel is closed when the block and its children have ended. A block that fails fails the scope (the first failure is what the scope throws) and closes the
 * channel with its exception, a cancelled one with its CancellationException: a consumer in another scope gets the buffered elements, then that exception. A
 * consumer in the scope is cancelled with it. In a `supervisorScope` only the channel delivers the exception.
 */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Produce(\$0, 0, \$1)")
public fun <E> CoroutineScope.produce(block: suspend ProducerScope<E>.() -> Unit): ReceiveChannel<E>

/** Like [produce], with a buffer of [capacity] elements. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Produce(\$0, \$1, \$2)")
public fun <E> CoroutineScope.produce(capacity: Int, block: suspend ProducerScope<E>.() -> Unit): ReceiveChannel<E>

/**
 * Calls [action] with each element until the channel is closed and drained, then throws the cause of the close if there is one. Inline, so the output is the
 * `for` loop (a cancellable one). Unlike Kotlin it does not cancel the channel when [action] throws.
 */
public suspend inline fun <E> ReceiveChannel<E>.consumeEach(action: (E) -> Unit) {
    for (element in this) action(element)
}

// ------------------------------------------------------------ the raw Go channels (S5-06) and the channels of this package are the same Go values

/** The Go channel `chan E` of this channel: the identity, for Go libraries and the raw `send` / `receive` / `select` of package `kotlin`. */
@GoIntrinsic("\$0")
public fun <E> Channel<E>.asGo(): Chan<E>

/** The Go channel `<-chan E`. */
@GoIntrinsic("\$0")
public fun <E> ReceiveChannel<E>.asGo(): RecvChan<E>

/** The Go channel `chan<- E`. */
@GoIntrinsic("\$0")
public fun <E> SendChannel<E>.asGo(): SendChan<E>

/** The coroutine channel of a Go `chan E`: the identity. */
@GoIntrinsic("\$0")
public fun <E> Chan<E>.asChannel(): Channel<E>

/** The coroutine channel of a Go `<-chan E`: the identity. */
@GoIntrinsic("\$0")
public fun <E> RecvChan<E>.asChannel(): ReceiveChannel<E>

/** The coroutine channel of a Go `chan<- E`: the identity. */
@GoIntrinsic("\$0")
public fun <E> SendChan<E>.asChannel(): SendChannel<E>
