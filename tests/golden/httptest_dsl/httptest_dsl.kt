import go.net.http.Handler
import go.net.http.HandlerFunc
import go.net.http.defaultClient
import gokotlin.http.*
import gokotlin.httptest.*

// P-277: gokotlin.httptest phase 1. serve / serveJson / bodyText on a handler built with the gokotlin.http DSL, a middleware tested through Server.handler, and withTestServer.
fun app(): Handler = newServeMux {
    get("/hello/{name}") { w, r -> w.text("Hello ${r.pathValue("name")}") }
    post("/echo") { w, r -> w.text(go.io.readAll(r.body).decodeToString(), 201) }
}

fun guarded(): Handler = server {
    routes { get("/ping") { w, _ -> w.text("pong") } }
    use { w, r, next ->
        if (r.header.get("X-Token") == "") w.status(401) else next.serveHTTP(w, r)
    }
}.handler!!

fun main() {
    val rec = app().serve("GET", "/hello/Alice")
    println("${rec.code} ${rec.bodyText()}")
    val echo = app().serve("POST", "/echo", "payload") { header.set("X-Test", "1") }
    println("${echo.code} ${echo.bodyText()}")
    val json = app().serveJson("POST", "/echo", mapOf("a" to 1))
    println("${json.code} ${json.bodyText()}")

    println(guarded().serve("GET", "/ping").code)
    println(guarded().serve("GET", "/ping") { header.set("X-Token", "t") }.bodyText())

    val text = withTestServer(app()) { srv ->
        val resp = defaultClient!!.get(srv.url + "/hello/Bob")
        resp.bodyText()
    }
    println(text)
    tail()
    middle()
}

// A Unit block as the last statement of a function (the common test form), and one in the middle of a function.
fun tail() {
    withTestServer(app()) { srv ->
        println(defaultClient!!.get(srv.url + "/hello/Tail").bodyText())
    }
}

fun middle() {
    println("before")
    withTestServer(app()) { srv ->
        println(defaultClient!!.get(srv.url + "/hello/Mid").bodyText())
    }
    println("after")
}
