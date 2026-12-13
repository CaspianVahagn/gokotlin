package api

import go.net.http.Handler
import gokotlin.GoTags
import gokotlin.http.*

// The code under test (P-277): a mux built with the gokotlin.http DSL and a middleware around it.
@GoTags("json")
data class Note(var text: String = "")

fun notes(): Handler = server {
    routes {
        get("/notes/{id}") { w, r -> w.text("note ${r.pathValue("id")}") }
        post("/notes") { w, r -> w.json(r.json(Note()), 201) }
    }
    use { w, r, next ->
        if (r.header.get("Authorization") == "") w.text("unauthorized", 401) else next.serveHTTP(w, r)
    }
}.handler!!
