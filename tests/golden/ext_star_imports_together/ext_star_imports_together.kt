import go.context.*
import gokotlin.concurrent.*
import gokotlin.http.*

// P-162 (GK-021, GK-030): the Go package context and both extensions star-imported together. `background()` is the one of go.context (gokotlin.concurrent has none
// of its own), `5.seconds` the one of gokotlin.concurrent (gokotlin.http has none of its own), so neither name is ambiguous.

fun main() {
    val ctx = background()
    val d = 5.seconds
    println(d)
    println(3L.minutes + 250.milliseconds)

    // the extension form of gokotlin.concurrent and the function form of go.context side by side
    val (timed, stop) = ctx.withTimeout(d)
    defer { stop() }
    val (child, cancel) = withCancel(timed)
    println("running: ${child.err() == null}")
    cancel()
    println("cancelled: ${child.err() != null}")
    println("todo: ${todo().err() == null}")

    // the durations of gokotlin.concurrent are the ones the http DSL's timeout fields take
    val srv = server(":8080") {
        readTimeout = 2.seconds
        writeTimeout = 1.minutes
    }
    println("${srv.readTimeout.seconds()} ${srv.writeTimeout.minutes()}")

    // group without a context: rooted at context.Background() inside gokotlin.concurrent
    var sum = 0
    group {
        go { sum += 1 }
    }
    println("group: $sum")
}
