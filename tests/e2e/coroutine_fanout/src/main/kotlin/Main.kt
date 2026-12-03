package fanout

import go.fmt.fprintf
import go.net.http.*
import go.net.http.newRequestWithContext
import go.net.http.httptest.*
import kotlinx.coroutines.*

/** One request on the coroutine's context (ADR-0029 section 4): cancelling the coroutine cancels the request. */
suspend fun fetch(url: String): String {
    val request = newRequestWithContext(goContext(), "GET", url, null)!!
    val response = defaultClient!!.`do`(request)!!
    try {
        check(response.statusCode == 200) { "$url answered ${response.status}" }
        return response.header.get("X-Shard")
    } finally {
        response.body!!.close()
    }
}

/**
 * The plan's M5 story: an HTTP fan-out on goroutines. Three shards are asked at once with `async` / `awaitAll`, a slow one is given up with
 * `withTimeout`, and one failing shard cancels the request that its sibling still has in flight. Returns the report, one line per step.
 */
fun report(): String = runBlocking {
    val lines = mutableListOf<String>()
    val ended = Chan<String>(4)
    val entered = Chan<Unit>(4)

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
        r.context()!!.done()!!.receive()
        ended.send("the client went away")
    }
    val server = newServer(mux)!!
    try {
        val answers = listOf(1, 2, 3).map { n -> async { fetch(server.url + "/shard/$n") } }.awaitAll()
        lines.add("fan-out: $answers")

        val slow = withTimeoutOrNull(200) { fetch(server.url + "/slow") }
        entered.receive()
        lines.add("slow shard: $slow, server saw: ${ended.receive()}")

        try {
            withTimeout(5000) {
                coroutineScope {
                    val waiting = async { fetch(server.url + "/slow") }
                    entered.receive() // the slow request is in flight before the broken one starts
                    val broken = async { fetch(server.url + "/broken") }
                    awaitAll(waiting, broken)
                }
            }
        } catch (e: IllegalStateException) {
            lines.add("failed: the shard answered 500")
        }
        lines.add("sibling request: ${ended.receive()}")
    } finally {
        server.close()
    }
    lines.joinToString("\n")
}
