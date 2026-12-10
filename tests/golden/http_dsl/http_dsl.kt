import go.context.background
import go.crypto.tls.VersionTLS12
import go.crypto.tls.VersionTLS13
import go.log.Logger
import go.net.http.*
import go.net.http.httptest.newRecorder
import go.net.http.httptest.newRequest
import gokotlin.concurrent.minutes
import gokotlin.concurrent.seconds
import gokotlin.http.*

// P-98: the routing and answer part of the net/http DSL, with go.net.http.* and gokotlin.http.* imported together:
// newServeMux() vs newServeMux { }, listenAndServe(addr, handler) vs listenAndServe(addr) { }. Handlers are exercised with httptest; nothing listens.

// one request through a handler: the status line of the answer, the content type and the body
fun call(h: Handler, method: String, path: String): String {
    val rec = newRecorder()!!
    h.serveHTTP(rec, newRequest(method, path, null)!!)
    return "$method $path -> ${rec.code} [${rec.header().get("Content-Type")}] ${rec.body!!.string()}"
}

class Item(val id: Int, val name: String)

// every route method, any, handle with a standalone newServeMux { }, answers
fun routing(): ServeMux = newServeMux {
    get("/items/{id}") { w, r -> w.text("get ${r.pathValue("id")}") }
    post("/items") { w, _ -> w.text("created", 201) }
    put("/items/{id}") { w, r -> w.text("put ${r.pathValue("id")}") }
    delete("/items/{id}") { w, _ -> w.status(204) }
    patch("/items/{id}") { w, r -> w.text("patch ${r.pathValue("id")}", 202) }
    head("/items") { w, _ -> w.header().set("X-Count", "2") }
    options("/items") { w, _ -> w.header().set("Allow", "GET, POST"); w.status(204) }
    any("/any") { w, r -> w.text("any ${r.method}") }
    any("POST example.com/host") { w, _ -> w.text("host route") }
    get("/json") { w, _ -> w.json(Item(7, "pen")) }
    get("/json/list") { w, _ -> w.json(listOf(1, 2, 3), 200) }
    handle("/sub/", newServeMux {
        get("/sub/a") { w, _ -> w.text("sub a") }
    })
}

// the standalone mux of the stub next to the DSL one
fun plain(): ServeMux {
    val mux = newServeMux()!!
    mux.handleFunc("/plain") { w, _ -> w.text("plain") }
    return mux
}

// handler = newServeMux { } in the block, then routes { } replacing it, then use { }
fun server1(): Server = server(":0") {
    handler = newServeMux {
        get("/first") { w, _ -> w.text("first") }
    }
    routes {
        get("/second") { w, _ -> w.text("second") }
        get("/blocked") { w, _ -> w.text("never") }
    }
    use { w, r, next ->
        if (r.url!!.path == "/blocked") w.text("blocked by middleware", 403) else next.serveHTTP(w, r)
    }
}

// the sample of the ticket: timeouts, tls, hooks, routes. It compiles to Go but main never calls it (it would listen).
fun serveForever() = listenAndServe(":8080") {
    readHeaderTimeout = 2.seconds
    readTimeout = 5.seconds
    writeTimeout = 10.seconds
    idleTimeout = 1.minutes
    maxHeaderBytes = 1 shl 20
    tlsConfig { minVersion = VersionTLS13.toUShort() }
    connState = { conn, _ -> println("conn from ${conn.remoteAddr()!!.string()}") }
    routes {
        get("/users/{id}") { w, r -> w.text("user ${r.pathValue("id")}") }
        post("/users") { w, _ -> w.status(201) }
    }
}

// the handler version of the stub and the TLS variant, never run
fun serveStub() = listenAndServe(":8081", routing())

fun serveSecure() = listenAndServeTLS(":8443", "cert.pem", "key.pem") {
    tlsConfig { minVersion = VersionTLS12.toUShort() }
    routes { get("/secure") { w, _ -> w.text("secure") } }
}

fun main() {
    val mux = routing()
    println(call(mux, "GET", "/items/5"))
    println(call(mux, "POST", "/items"))
    println(call(mux, "PUT", "/items/5"))
    println(call(mux, "DELETE", "/items/5"))
    println(call(mux, "PATCH", "/items/5"))
    println(call(mux, "HEAD", "/items"))
    println(call(mux, "OPTIONS", "/items"))
    println(call(mux, "GET", "/any"))
    println(call(mux, "DELETE", "/any"))
    println(call(mux, "GET", "/json"))
    println(call(mux, "GET", "/json/list"))
    println(call(mux, "GET", "/sub/a"))
    println(call(mux, "POST", "http://example.com/host"))
    println(call(mux, "POST", "/host"))
    println(call(mux, "GET", "/nothing"))
    println(call(mux, "PATCH", "/items"))
    println(call(plain(), "GET", "/plain"))

    val srv = server1()
    println(srv.addr)
    println(call(srv.handler!!, "GET", "/second"))
    println(call(srv.handler!!, "GET", "/first"))
    println(call(srv.handler!!, "GET", "/blocked"))
}
