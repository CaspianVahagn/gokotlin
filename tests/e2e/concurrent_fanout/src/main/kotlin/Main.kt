package fanout

import go.context.Context
import go.context.background
import go.fmt.fprintf
import go.net.http.*
import go.net.http.httptest.newServer
import go.sync.Mutex
import gokotlin.concurrent.*

/** One request on ctx: a cancelled context makes the Go call return at once, with the error of the context thrown as a GoError. */
fun fetch(ctx: Context, url: String): String {
    val request = newRequestWithContext(ctx, "GET", url, null)
    val response = defaultClient!!.`do`(request)
    defer { response.body!!.close() }
    check(response.statusCode == 200) { "shard answered ${response.statusCode}" }
    return response.header.get("X-Shard")
}

/**
 * The Go-native fan-out (P-99): three shards are asked at once by a `group`, a slow one is given up by a deadline of the context, and one failing shard
 * cancels the request that its sibling still has in flight. Returns the report, one line per step.
 */
fun report(): String {
    val lines = mutableListOf<String>()
    val ended = Chan<String>(4)
    val entered = Chan<Unit>(4)

    val mux = newServeMux()
    for (n in 1..3) {
        mux.handleFunc("/shard/$n") { w, _ ->
            w.header().set("X-Shard", "shard-$n")
            fprintf(w, "ok")
        }
    }
    mux.handleFunc("/broken") { w, _ -> w.writeHeader(500) }
    // the slow shard holds the request until the client goes away
    mux.handleFunc("/slow") { _, r ->
        entered.send(Unit)
        r.context().done()!!.receive()
        ended.send("the client went away")
    }
    val server = newServer(mux)
    defer { server.close() }

    val (ctx, cancel) = background().withTimeout(10.seconds)
    defer { cancel() }

    // fan-out: every goroutine appends its answer under a lock
    val mu = Mutex()
    val answers = mutableListOf<String>()
    group(ctx) { gctx ->
        for (n in 1..3) {
            go {
                val answer = fetch(gctx, server.url + "/shard/$n")
                mu.withLock { answers.add(answer) }
            }
        }
    }
    lines.add("fan-out: ${answers.sorted()}")

    // a deadline: the slow shard is given up, the Go call returns with the error of the context
    val (limited, stop) = ctx.withTimeout(200.milliseconds)
    defer { stop() }
    try {
        group(limited) { gctx -> go { fetch(gctx, server.url + "/slow") } }
    } catch (e: GoError) {
        lines.add("slow shard: given up, ${e.message!!.substringAfterLast(": ")}")
    }
    entered.receive()
    lines.add("server saw: ${ended.receive()}")

    // a failing shard cancels its sibling's request, the exception comes out of group
    try {
        group(ctx) { gctx ->
            go { fetch(gctx, server.url + "/slow") }
            go {
                entered.receive() // the slow request is in flight before the broken one starts
                fetch(gctx, server.url + "/broken")
            }
        }
    } catch (e: IllegalStateException) {
        lines.add("failed: ${e.message}")
    }
    lines.add("sibling request: ${ended.receive()}")

    // select on the context: done as soon as the deadline or the cancel comes
    val (last, finish) = ctx.withCancel()
    finish()
    var done = false
    select {
        onDone(last) { done = true }
        onAfter(1.seconds) { }
    }
    lines.add("group is done: $done")
    return lines.joinToString("\n")
}
