import go.net.http.Handler
import gokotlin.http.*
import gokotlin.httptest.*

// P-319 (RW-14): Handler.wrap puts a middleware around a plain Handler (a mux), like Server.use does for a server; two wraps nest, the last is the outermost.
fun app(): Handler = newServeMux {
    get("/ping") { w, _ -> w.text("pong") }
}.wrap { w, r, next ->
    w.header().set("X-Inner", "1")
    next.serveHTTP(w, r)
}.wrap { w, r, next ->
    if (r.header.get("X-Token") == "") w.status(401) else next.serveHTTP(w, r)
}

fun main() {
    println(app().serve("GET", "/ping").code)
    val ok = app().serve("GET", "/ping") { header.set("X-Token", "t") }
    println("${ok.code} ${ok.bodyText()} ${ok.header().get("X-Inner")}")
}
