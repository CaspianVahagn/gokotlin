package app.web

import app.store.TodoStore
import go.github.com.gin_gonic.gin.*

/** Counts the requests; the count is answered in `X-Request-Count`. */
class Counter {
    var n = 0L
}

fun newRouter(store: TodoStore): Engine {
    val r = new()!!
    val counter = Counter()
    r.use({ c ->
        counter.n++
        c.header("X-Request-Count", counter.n.toString())
        c.next()
    })
    r.get("/todos", { c -> listTodos(store, c) })
    r.get("/todos/:id", { c -> getTodo(store, c) })
    r.get("/todos/:id/xml", { c -> xmlSummary(store, c) })
    r.post("/todos", { c -> createTodo(store, c) })
    r.patch("/todos/:id", { c -> patchTodo(store, c) })
    r.delete("/todos/:id", { c -> deleteTodo(store, c) })
    return r
}
