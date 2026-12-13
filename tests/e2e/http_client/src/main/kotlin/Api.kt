package api

import go.net.http.Handler
import gokotlin.GoTags
import gokotlin.concurrent.milliseconds
import gokotlin.http.*

// P-292: the server side of the client tests, built with the gokotlin.http server DSL.
@GoTags("json")
data class User(var id: Int = 0, var name: String = "anonymous")

fun backend(): Handler = server {
    routes {
        get("/hello") { w, _ -> w.text("hello") }
        get("/users/{id}") { w, r -> w.json(User(r.pathValue("id").toInt(), "user-" + r.pathValue("id"))) }
        get("/users") { w, _ -> w.json(listOf(User(1, "a"), User(2, "b"))) }
        get("/stats") { w, _ -> w.json(mapOf("count" to 3, "ok" to true)) }
        get("/partial") { w, _ -> w.text("""{"id":5}""") }
        post("/echo") { w, r -> w.text(r.header.get("Content-Type") + "|" + go.io.readAll(r.body).decodeToString()) }
        post("/users") { w, r -> w.json(r.json(User()), 201) }
        get("/slow") { w, _ ->
            go.time.sleep(300.milliseconds)
            w.text("late")
        }
    }
}.handler!!
