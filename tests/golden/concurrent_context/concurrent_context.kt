import go.context.Context
import go.context.background
import go.time.now
import gokotlin.concurrent.*

// P-99: the context constructors of gokotlin.concurrent are the functions of Go's context package; each returns (ctx, cancel) that `val (ctx, cancel) = ...` takes apart

class RequestId(val value: String)

// ctx.Value(key): the key is any comparable value, a Go program uses an unexported type; here a class of the program
val requestKey = RequestId("key")

fun describe(ctx: Context): String {
    val deadline = ctx.deadline().second
    val id = ctx.value(requestKey) as RequestId?
    return "deadline=$deadline id=${id?.value}"
}

fun main() {
    // durations are `time.Second * 2` and the like
    println(2.seconds)
    println(1500.milliseconds)
    println(3L.minutes)
    println(90.minutes)
    println(2.hours + 30.minutes)
    println(250.microseconds + 5.nanoseconds)

    val root = background()
    println(describe(root))

    // WithCancel: cancel stops the context, and its children
    val (ctx, cancel) = root.withCancel()
    val (child, cancelChild) = ctx.withTimeout(1.hours)
    defer { cancelChild() }
    println("running: done=${ctx.done() != null} child deadline=${child.deadline().second}")
    cancel()
    println("cancelled: " + isDone(child))

    // WithTimeout / WithDeadline
    val (timed, stopTimed) = root.withTimeout(5.milliseconds)
    defer { stopTimed() }
    println("timeout: " + describe(timed))
    val (dated, stopDated) = root.withDeadline(now().add(1.hours))
    defer { stopDated() }
    println("deadline: " + describe(dated))

    // WithValue
    val withId = root.withValue(requestKey, RequestId("req-7"))
    println("value: " + describe(withId))
    val (inner, stopInner) = withId.withCancel()
    defer { stopInner() }
    println("inherited: " + describe(inner))
}

// P-131: `Err()` of a context is a value, null while it is running
fun isDone(ctx: Context): Boolean = ctx.err() != null
