// the context of a coroutine goes into a Go library call (ADR-0029 section 4, P-34): a blocked HTTP request is cancelled with its coroutine.
// goContext() is the context of the calling suspend function, as the go.context.Context that http.NewRequestWithContext takes.
import go.fmt.fprintf
import go.net.http.*
import go.net.http.newRequestWithContext
import go.net.http.httptest.*
import kotlinx.coroutines.*

// one request on the coroutine's context: the status line of the answer, or the error of the Go call
suspend fun fetch(url: String): String {
    val request = newRequestWithContext(goContext(), "GET", url, null)!!
    val response = defaultClient!!.`do`(request)!!
    response.body!!.close()
    return response.status
}

fun main() = runBlocking<Unit> {
    val release = Chan<Unit>()
    val entered = Chan<Unit>(4)
    val ended = Chan<String>(4)

    val mux = newServeMux()!!
    mux.handleFunc("/fast") { w, _ -> fprintf(w, "fast") }
    // the slow handler holds the request until the client goes away (its context is done) or the test lets it go
    mux.handleFunc("/slow") { w, r ->
        entered.send(Unit)
        select {
            onReceive(r.context()!!.done()!!) { ended.send("the client went away") }
            onReceive(release) { ended.send("released") }
        }
    }
    val server = newServer(mux)!!
    try {
        println("fast: ${fetch(server.url + "/fast")}")

        // withTimeout cancels the coroutine, the blocked Go call returns, and the exception is the timeout's
        try {
            withTimeout(300) { fetch(server.url + "/slow") }
        } catch (e: TimeoutCancellationException) {
            println("timeout: ${e.message}")
        }
        entered.receive()
        println("server: ${ended.receive()}")

        // the Go error itself, caught inside the coroutine, is a GoError; net/http names the cause of the context in it (here the timeout's message)
        val inside = withTimeoutOrNull(300) {
            try {
                fetch(server.url + "/slow")
            } catch (e: GoError) {
                println("caught inside: a GoError, caused by the timeout=${e.message!!.endsWith("Timed out waiting for 300 ms")}")
                throw e
            }
        }
        println("withTimeoutOrNull: $inside")
        entered.receive()
        println("server: ${ended.receive()}")

        // a cancelled job is cancelled, not failed: its scope goes on
        coroutineScope {
            val job = launch { fetch(server.url + "/slow") }
            entered.receive()
            job.cancelAndJoin()
            println("job cancelled: ${job.isCancelled}")
        }
        println("server: ${ended.receive()}")

        // without a deadline the same call is not interrupted: no context was cancelled
        println("again: ${fetch(server.url + "/fast")}")
    } finally {
        release.close()
        server.close()
    }
}
