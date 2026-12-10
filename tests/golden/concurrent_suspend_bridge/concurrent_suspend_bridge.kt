import go.context.Context
import go.context.background
import go.fmt.fprintf
import go.net.http.*
import go.net.http.httptest.newServer
import kotlinx.coroutines.delay
import kotlinx.coroutines.goContext
import gokotlin.concurrent.*

// P-100: runSuspending(gctx) { } calls suspend code with the Go context of a group: its deadline and the first-failure cancellation reach the suspend code,
// and its exceptions reach the group. The block is spliced: `userName(gctx, 7)`.

class IdTooBig(val id: Int) : Exception("id $id is too big")

suspend fun userName(id: Int): String {
    delay(1)
    if (id > 100) throw IdTooBig(id)
    return "user-$id"
}

// a suspend function that holds a Go request open: it returns when the context is cancelled
suspend fun slowFetch(url: String): String {
    val request = newRequestWithContext(goContext<Context>(), "GET", url, null)
    val response = defaultClient!!.`do`(request)
    defer { response.body!!.close() }
    return "answered"
}

suspend fun sleepy(): String {
    delay(10_000)
    return "slept"
}

fun main() {
    val entered = Chan<Unit>(1)
    val mux = newServeMux()!!
    mux.handleFunc("/slow") { _, r ->
        entered.send(Unit)
        r.context().done()!!.receive()
    }
    val server = newServer(mux)!!
    defer { server.close() }

    // (a) a suspend function called with the context of the group
    val names = Chan<String>(3)
    group(background()) { gctx ->
        for (id in 1..3) go { names.send(runSuspending(gctx) { userName(id) }) }
    }
    names.close()
    val got = mutableListOf<String>()
    for (n in names) got.add(n)
    println("names: ${got.sorted()}")

    // (b) the first failure of the group cancels the suspend call of the sibling
    try {
        group(background()) { gctx ->
            go {
                try {
                    runSuspending(gctx) { slowFetch(server.url + "/slow") }
                } catch (e: Throwable) {
                    println("sibling stopped early")
                    throw e
                }
            }
            go {
                entered.receive()
                throw IllegalStateException("shard down")
            }
        }
    } catch (e: IllegalStateException) {
        println("group failed: ${e.message}")
    }

    // (c) an exception of the suspend code is thrown again by group
    try {
        group(background()) { gctx ->
            go { println(runSuspending(gctx) { userName(500) }) }
        }
    } catch (e: IdTooBig) {
        println("group threw: ${e.message}")
    }

    // (d) a deadline of the context reaches the suspend code
    val (ctx, cancel) = background().withTimeout(50.milliseconds)
    defer { cancel() }
    try {
        runSuspending(ctx) { sleepy() }
    } catch (e: Throwable) {
        println("deadline reached the suspend code")
    }
}
