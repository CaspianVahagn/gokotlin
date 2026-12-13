import go.fmt.fprintf
import go.net.http.Client
import go.net.http.Request
import go.net.http.Transport
import go.net.http.defaultTransport
import go.net.http.errUseLastResponse
import go.net.http.httptest.newServer
import go.net.http.newServeMux
import go.net.http.redirect

// P-304: a func value that Go made (a Go field of a func type with an `error`) goes back to Go as it is, without the reader of P-76 and the wrapper of P-65
fun main() {
    val mux = newServeMux()!!
    mux.handleFunc("/a") { w, r -> redirect(w, r, "/b", 302) }
    mux.handleFunc("/b") { w, _ -> fprintf(w, "b") }
    val server = newServer(mux)!!
    try {
        // the policy is a Kotlin lambda (Go's func literal, P-287) that Go holds: read from one field and written into another, it is Go's value
        val first = Client()
        first.checkRedirect = { req: Request, _: List<Request> ->
            println("policy: redirect to " + req.url.path)
            errUseLastResponse
        }
        val second = Client()
        second.checkRedirect = first.checkRedirect
        val response = second.get(server.url + "/a")
        println(response.status)
        response.body!!.close()

        // a Go field that Go set (http.DefaultTransport's dialer), directly and through a local that only goes back to Go
        val base = defaultTransport as Transport
        val direct = Transport()
        direct.dialContext = base.dialContext
        val viaLocal = Transport()
        val dial = base.dialContext
        viaLocal.dialContext = dial
        for (t in listOf(direct, viaLocal)) {
            val client = Client()
            client.transport = t
            val r = client.get(server.url + "/b")
            println(r.status)
            r.body!!.close()
        }

        // a local that Kotlin also calls stays Kotlin's function value: Go gets it through the wrapper again
        val policy = first.checkRedirect!!
        println(policy(response.request!!, emptyList()) == errUseLastResponse)
        val third = Client()
        third.checkRedirect = policy
        val again = third.get(server.url + "/a")
        println(again.status)
        again.body!!.close()
    } finally {
        server.close()
    }
}
