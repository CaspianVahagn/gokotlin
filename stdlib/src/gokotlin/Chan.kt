@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlin

import gokotlin.internal.GoIntrinsic

// Go channels and `select` (S5-06, docs/spec/06-go-interop.md). Package `kotlin`, so that they are visible without an import, like the other interop intrinsics.
//
// The three types are marker types of the Go channel types (TypeMapper): `Chan<T>` is `chan T`, `RecvChan<T>` is `<-chan T`, `SendChan<T>` is `chan<- T`.
// `Chan<T>` is a subtype of both, as a Go bidirectional channel is assignable to either direction; the operations are extension functions of the direction
// that they need, so a `RecvChan` cannot send and (as in Go) cannot be closed.

/** The receive-only end of a Go channel, `<-chan T`. */
public interface RecvChan<T>

/**
 * The receive-only end of a Go channel of a struct by value, `<-chan time.Time` (P-137, Q441): Kotlin holds a struct as a pointer, so the elements cannot be
 * the elements of a `RecvChan<Time>` (`<-chan *time.Time`), and a bridge goroutine would leak (`time.After` never closes its channel). The element is
 * converted when it is received: `receive()` is `rt.Ptr(<-ch)`, `onReceive(ch) { t -> }` is `case _t := <-ch:` and `t := &_t`.
 */
public interface RecvValChan<T>

/** The send-only end of a Go channel, `chan<- T`. */
public interface SendChan<T>

/** A Go channel `chan T`: `Chan<T>()` is unbuffered, `Chan<T>(n)` has a buffer of `n` values. */
public class Chan<T> : RecvChan<T>, SendChan<T> {
    @GoIntrinsic("make(\$R)")
    public constructor()

    @GoIntrinsic("make(\$R, \$0)")
    public constructor(capacity: Int)
}

/**
 * `ch.send(v)` is the Go statement `ch <- v`. It blocks until a receiver takes the value (or the buffer has room), and panics when the channel is closed.
 * A statement: IrToGo emits the Go send, so the call cannot be used as a value.
 */
public fun <T> SendChan<T>.send(value: T): Unit

/** `ch.receive()` is `<-ch`: blocks for a value; on a closed, drained channel it returns the zero value of `T` (use [receiveOk] to tell). */
@GoIntrinsic("<-\$0")
public fun <T> RecvChan<T>.receive(): T

/** `ch.receiveOk()` is `v, ok := <-ch` as a pair: `ok` is false when the channel is closed and drained. Destructure it: `val (v, ok) = ch.receiveOk()`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.RecvOk(\$0)")
public fun <T> RecvChan<T>.receiveOk(): Pair<T, Boolean>

/** `ch.receive()` of a channel of a struct by value (`<-time.After(d)`): `rt.Ptr(<-ch)`. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.Ptr(<-\$0)")
public fun <T> RecvValChan<T>.receive(): T

/** `ch.receiveOk()` of a channel of a struct by value. */
@GoIntrinsic("`github.com/CaspianVahagn/gokotlin/rt`.RecvOkPtr(\$0)")
public fun <T> RecvValChan<T>.receiveOk(): Pair<T, Boolean>

/** `ch.close()` is `close(ch)`: a receiver sees the rest of the buffer, then zero values; sending to it, or closing it again, panics. */
@GoIntrinsic("close(\$0)", statement = true)
public fun <T> SendChan<T>.close(): Unit

/** `for (x in ch)` is `for x := range ch`: receives until the channel is closed and drained. */
public operator fun <T> RecvChan<T>.iterator(): Iterator<T>

/** `for (t in ticker.c)` over a channel of a struct by value: `for _t1 := range ch` and `t := &_t1` (P-140). */
public operator fun <T> RecvValChan<T>.iterator(): Iterator<T>

/**
 * `ch.trySend(v)` is a Go `select` with `default`: true when the value was sent, false when no receiver is ready and the buffer is full. It never blocks; sending
 * to a closed channel panics, as `send` does.
 */
public inline fun <T> SendChan<T>.trySend(value: T): Boolean = select {
    onSend(this@trySend, value) { true }
    default { false }
}

/**
 * `ch.tryReceive()` is a Go `select` with `default`: a value that is there, else null. It never blocks. A closed and drained channel gives null too, as an empty
 * one does (`receiveOk` tells the two apart); so does a null value that was sent.
 */
public inline fun <T> RecvChan<T>.tryReceive(): T? {
    var result: T? = null
    select {
        onReceiveOk(this@tryReceive) { value, ok -> if (ok) result = value }
        default { }
    }
    return result
}

/** [tryReceive] of a channel of a struct by value (`time.After`, `Ticker.C`). */
@kotlin.internal.LowPriorityInOverloadResolution
public inline fun <T> RecvValChan<T>.tryReceive(): T? {
    var result: T? = null
    select {
        onReceiveOk(this@tryReceive) { value, ok -> if (ok) result = value }
        default { }
    }
    return result
}

/** The scope of the block of [select]: its calls are the cases of the Go `select` and nothing else may be written in the block. [R] is the value of the cases. */
public class SelectScope<R> {
    /** `case v := <-ch:`: runs [block] with the received value. */
    public inline fun <T> onReceive(ch: RecvChan<T>, block: (T) -> R): Unit

    /** `case v, ok := <-ch:`: [block] gets `ok` too, false when the channel is closed and drained. */
    public inline fun <T> onReceiveOk(ch: RecvChan<T>, block: (T, Boolean) -> R): Unit

    /** `case _t := <-ch:` and `t := &_t` for a channel of a struct by value (`time.After`, `Ticker.C`, P-137). */
    @kotlin.internal.LowPriorityInOverloadResolution
    public inline fun <T> onReceive(ch: RecvValChan<T>, block: (T) -> R): Unit

    /** `case _t, ok := <-ch:` for a channel of a struct by value. */
    @kotlin.internal.LowPriorityInOverloadResolution
    public inline fun <T> onReceiveOk(ch: RecvValChan<T>, block: (T, Boolean) -> R): Unit

    /** `case ch <- value:`: runs [block] after the send. */
    public inline fun <T> onSend(ch: SendChan<T>, value: T, block: () -> R): Unit

    /** `default:`: runs [block] when no other case is ready. At most one. */
    public inline fun default(block: () -> R): Unit
}

/**
 * `select { onReceive(ch) { v -> … }; onSend(ch, v) { … }; default { … } }` is the Go `select`: it waits until one case can proceed and runs that case
 * (a random one among several ready ones, Go's rule). Only the calls of [SelectScope] may appear in the block. A statement, like `go`.
 * The value of the `select` is that of the case that ran, so `val x = select { onReceive(ch) { it }; default { 0 } }` and `return select { ... }` work; a
 * `select` whose every case returns or throws needs nothing behind it.
 * The functions are `inline`, so a case block may `return` from the function, `break` / `continue` a loop around the `select` (IrToGo labels what Go's
 * `break`-leaves-the-select rule needs) and `return@onReceive` to end the case (P-31).
 */
public inline fun <R> select(block: SelectScope<R>.() -> Unit): R
