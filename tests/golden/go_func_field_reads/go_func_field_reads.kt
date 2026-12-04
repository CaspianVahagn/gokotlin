import go.net.http.Client
import go.net.http.Request
import go.net.http.errUseLastResponse
import go.net.http.newRequest

// P-76: a Go function field is read as a Kotlin lambda; its `error` result is the returned GoError? (null for nil), a nil function is null
fun main() {
    val client = Client()
    println(client.checkRedirect == null)
    client.checkRedirect = { req: Request, via: List<Request> ->
        println("policy for " + req.url!!.path + " after " + via.size)
        if (via.size >= 1) errUseLastResponse else null
    }
    println(client.checkRedirect != null)
    val policy = client.checkRedirect!!
    val req = newRequest("GET", "http://example.invalid/next", null)!!
    println(policy(req, emptyList()) == null)
    val stop = policy(req, listOf(req))
    println(stop == errUseLastResponse)
    println(stop!!.message)
}
