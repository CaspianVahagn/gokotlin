import go.fmt.fprintln
import go.io.discard
import go.net.Addr
import go.net.Conn
import go.net.Listener
import go.net.listen
import go.net.splitHostPort
import go.net.http.Client
import go.net.http.Request
import go.net.http.Response
import go.net.http.RoundTripper
import go.net.http.newRequest

// P-315 (RW-03, RW-16, ADR-0048 amendment P-315): a Kotlin implementation of a Go interface method may declare a checked result nullable and return null, Go gets
// `(nil, nil)` / `nil`; a call through the interface keeps the non-null result and checks it. `io.Discard` and `net.Listener.Addr` need no `!!`.

// http.Client checks the nil itself: "returned a nil *Response with a nil error"
class NoResponse : RoundTripper {
    var calls = 0

    override fun roundTrip(p0: Request): Response? {
        calls++
        return null
    }
}

// nullable in the declaration, a value or null by the request
class Canned : RoundTripper {
    override fun roundTrip(p0: Request): Response? {
        if (p0.url.path == "/none") return null
        val r = Response()
        r.statusCode = 204
        r.request = p0
        return r
    }
}

// the return type inferred as `Response?` (a bare `= null` is `Nothing?`, which stays Kotlin's error: write the type)
class Inferred : RoundTripper {
    override fun roundTrip(p0: Request) = if (p0.method == "HEAD") Response() else null
}

// an interface method listed non-null (net.Listener.Addr), implemented in Kotlin without an address
class Detached : Listener {
    override fun accept(): Conn = throw IllegalStateException("closed")
    override fun close() {}
    override fun addr(): Addr? = null
}

fun send(client: Client, url: String): String =
    try {
        "status " + client.`do`(newRequest("GET", url, null)).statusCode
    } catch (e: GoError) {
        e.message ?: ""
    }

fun main() {
    val none = NoResponse()
    val client = Client()
    client.transport = none
    println(send(client, "http://example.invalid/"))
    println(none.calls)

    val canned = Client()
    canned.transport = Canned()
    println(send(canned, "http://example.invalid/ok"))
    println(send(canned, "http://example.invalid/none"))

    val inferred = Client()
    inferred.transport = Inferred()
    println(send(inferred, "http://example.invalid/"))

    // Kotlin calls: through the class the result is nullable, through the Go interface it is non-null and checked
    val req = newRequest("GET", "http://example.invalid/ok", null)
    val c = Canned()
    println(c.roundTrip(req)?.statusCode)
    val asInterface: RoundTripper = c
    println(asInterface.roundTrip(req).statusCode)
    val empty: RoundTripper = NoResponse()
    try {
        println(empty.roundTrip(req).statusCode)
    } catch (e: NullPointerException) {
        println("NPE: " + e.message)
    }
    val detached: Listener = Detached()
    println(Detached().addr() == null)
    try {
        println(detached.addr().network())
    } catch (e: NullPointerException) {
        println("NPE: " + e.message)
    }

    // RW-16: no `!!` on io.Discard and on the address of a listener
    println(fprintln(discard, "dropped"))
    val l = listen("tcp", "127.0.0.1:0")
    val (host, _) = splitHostPort(l.addr().toString())
    println(host + " " + l.addr().network())
    l.close()
}
