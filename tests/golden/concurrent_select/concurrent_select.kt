import go.context.Context
import go.time.Duration
import gokotlin.concurrent.*

// P-99: the select cases of gokotlin.concurrent are Go's `case <-ctx.Done():`, `case <-time.After(d):` and `case <-ticker.C:`; the jump rules of P-31 hold in them

// a result before the deadline: onReceive and onDone in one select
fun first(ctx: Context, results: Chan<String>): String {
    var answer = ""
    select {
        onReceive(results) { r -> answer = "result $r" }
        onDone(ctx) { answer = "gave up" }
    }
    return answer
}

// break out of the loop from the closed channel, `return` from the cancelled context (ctx stays open here)
fun drain(ctx: Context, ch: Chan<Int>): Int {
    var total = 0
    while (true) {
        select {
            onReceiveOk(ch) { v, ok ->
                if (!ok) break
                total += v
            }
            onDone(ctx) { return -1 }
        }
    }
    return total
}

// return@onDone ends the case and the loop goes on, break leaves the labelled loop (a plain Go break would only leave the select)
fun pollUntilDone(ctx: Context, ch: Chan<Int>): Int {
    var polls = 0
    while (true) {
        select {
            onReceive(ch) { polls += it }
            onDone(ctx) {
                if (polls < 0) return@onDone
                break
            }
        }
        polls++
    }
    return polls
}

// a timeout without a context
fun waitFor(ch: Chan<String>, limit: Duration): String {
    var answer = ""
    select {
        onReceive(ch) { answer = it }
        onAfter(limit) { answer = "timeout" }
    }
    return answer
}

// a computed duration: Go evaluates the arguments of all cases once, when the select is reached, so the temporary of the inlined `.milliseconds` is declared before it
fun scaled(ch: Chan<String>, n: Int): String {
    var answer = ""
    select {
        onReceive(ch) { answer = it }
        onAfter((n * 2).milliseconds) { answer = "timeout after ${n * 2} ms" }
    }
    return answer
}

// a ticker: three ticks, then the loop ends
fun ticks(): Int {
    val t = ticker(1.milliseconds)
    defer { t.stop() }
    var n = 0
    while (n < 3) {
        select {
            onTick(t) { n++ }
            onAfter(5.seconds) { return -1 }
        }
    }
    return n
}

fun main() {
    val (ctx, cancel) = background().withCancel()
    val results = Chan<String>(1)
    results.send("a")
    println(first(ctx, results))
    cancel()
    println(first(ctx, Chan<String>()))

    val nums = Chan<Int>(2)
    nums.send(2)
    nums.send(3)
    nums.close()
    val (open, closeOpen) = background().withCancel()
    println(drain(open, nums))
    closeOpen()
    println(pollUntilDone(ctx, Chan<Int>()))

    val (timed, stop) = background().withTimeout(5.milliseconds)
    defer { stop() }
    select {
        onDone(timed) {
            try {
                timed.err() // a Go error value is thrown as a GoError
            } catch (e: GoError) {
                println("deadline: ${e.message}")
            }
        }
        onAfter(2.seconds) { println("too late") }
    }

    println(waitFor(Chan<String>(), 3.milliseconds))
    val ready = Chan<String>(1)
    ready.send("ready")
    println(waitFor(ready, 1.seconds))
    println(scaled(Chan<String>(), 3))
    println(ticks())
}
