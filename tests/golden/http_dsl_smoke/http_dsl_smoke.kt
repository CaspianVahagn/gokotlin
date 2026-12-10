import go.net.http.httptest.newRecorder
import go.net.http.httptest.newRequest
import gokotlin.concurrent.milliseconds
import gokotlin.concurrent.seconds
import gokotlin.http.*

// P-98 smoke: the extension mechanism (`import gokotlin.http.*`), a block, routes, an answer helper. The full API is the case http_dsl.
fun main() {
    val srv = server(":8080") {
        readTimeout = 5.seconds
        writeTimeout = 250.milliseconds
        maxHeaderBytes = 1 shl 20
        routes {
            get("/users/{id}") { w, r -> w.text("user ${r.pathValue("id")}") }
            post("/users") { w, _ -> w.status(201) }
        }
    }
    println(srv.addr)
    println(srv.readTimeout.seconds())
    println(srv.maxHeaderBytes)
    val rec = newRecorder()!!
    srv.handler!!.serveHTTP(rec, newRequest("GET", "/users/7", null)!!)
    println(rec.code)
    println(rec.body!!.string())
    val rec2 = newRecorder()!!
    srv.handler!!.serveHTTP(rec2, newRequest("DELETE", "/users/7", null)!!)
    println(rec2.code)
}

fun guarded(): go.net.http.Server = server {
    routes { get("/ping") { w, _ -> w.text("pong") } }
    use { w, r, next ->
        if (r.method == "DELETE") w.status(405) else next.serveHTTP(w, r)
    }
}
