import gokotlin.GoTags
import gokotlin.concurrent.seconds
import gokotlin.http.*
import gokotlin.httptest.*

// P-292: the client of gokotlin.http against a withTestServer server: text get, post, a JSON target, a status error.
@GoTags("json")
data class User(var id: Int = 0, var name: String = "anonymous")

fun backend() = newServeMux {
    get("/hello") { w, _ -> w.text("hello") }
    get("/users/{id}") { w, r -> w.json(User(r.pathValue("id").toInt(), "u" + r.pathValue("id"))) }
    post("/echo") { w, r -> w.text(go.io.readAll(r.body).decodeToString()) }
}

fun hello(base: String): String {
    val c = client { baseUrl = base; timeout = 5.seconds }
    return c.get("/hello")
}

fun user(base: String): User {
    val c = client { baseUrl = base }
    return c.get("/users/3", User())
}

fun main() {
    withTestServer(backend()) { srv ->
        println(hello(srv.url))
        println(user(srv.url))
        val c = client { baseUrl = srv.url + "/" }
        println(c.post("echo", "ping"))
        try {
            c.get("/nope")
        } catch (e: GoError) {
            println("${e.httpStatus}")
        }
    }
}
