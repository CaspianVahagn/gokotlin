import go.context.Context
import go.context.background
import go.fmt.fprintf
import go.net.http.*
import go.net.http.httptest.newServer
import go.strconv.atoi
import gokotlin.concurrent.*

// P-99: group(ctx) { gctx -> go { } } is errgroup for Kotlin exceptions. The first goroutine that fails cancels gctx, a Go library call that has gctx returns early,
// and the exception is thrown again when the group ends. A bare `go { }` outside a group keeps Go's rule: a panic ends the process.

// one request on ctx: with a cancelled ctx the Go call returns at once with an error, which is thrown as a GoError
fun fetch(ctx: Context, url: String): String {
    val request = newRequestWithContext(ctx, "GET", url, null)
    val response = defaultClient!!.`do`(request)
    defer { response.body!!.close() }
    check(response.statusCode == 200) { "shard answered ${response.statusCode}" }
    return response.header.get("X-Shard")
}

fun main() {
    val entered = Chan<Unit>(2)
    val ended = Chan<String>(2)
    val mux = newServeMux()!!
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
    val server = newServer(mux)!!
    defer { server.close() }

    val (ctx, cancel) = background().withTimeout(10.seconds)
    defer { cancel() }

    // no failure: group waits for all goroutines
    val shards = Chan<String>(3)
    group(ctx) { gctx ->
        for (n in 1..3) go { shards.send(fetch(gctx, server.url + "/shard/$n")) }
    }
    shards.close()
    val answers = mutableListOf<String>()
    for (s in shards) answers.add(s)
    println("shards: ${answers.sorted()}")

    // the first failure cancels the request of the sibling and is thrown by group
    try {
        group(ctx) { gctx ->
            go {
                try {
                    fetch(gctx, server.url + "/slow")
                } catch (e: GoError) {
                    println("sibling stopped early")
                    throw e
                }
            }
            go {
                entered.receive() // the slow request is in flight before the broken one starts
                fetch(gctx, server.url + "/broken")
            }
        }
    } catch (e: IllegalStateException) {
        println("group failed: ${e.message}")
    }
    println("server: ${ended.receive()}")

    // a Go error that a call threw is a failure too, and group { } needs no context of its own
    try {
        group { go { atoi("x") } }
    } catch (e: GoError) {
        println("go error: ${e.message}")
    }

    // the context of the group is cancelled with its parent: a goroutine waits for it in a select
    val (parent, stop) = background().withCancel()
    group(parent) { gctx ->
        go {
            select {
                onDone(gctx) { println("goroutine saw the cancellation") }
                onAfter(5.seconds) { println("too late") }
            }
        }
        stop()
    }

    // inside a group `go` is the goroutine of the group; the raw goroutine, which is not recovered and not waited for, is `kotlin.go`
    val raw = Chan<String>(1)
    group { kotlin.go { raw.send("a raw goroutine") } }
    println(raw.receive())
}
