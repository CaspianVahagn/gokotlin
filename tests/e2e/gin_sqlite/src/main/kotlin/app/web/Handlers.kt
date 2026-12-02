package app.web

import app.model.*
import app.store.TodoStore
import go.github.com.gin_gonic.gin.*
import go.net.http.*
import go.strconv.*

private fun fail(c: Context, status: Int, message: String) {
    val body: H = mapOf("error" to message, "status" to status)
    c.json(status, body)
}

private fun idOf(c: Context): Long? {
    val r = parseIntResult(c.param("id"), 10, 64)
    return if (r.isSuccess) r.getOrThrow() else null
}

fun listTodos(store: TodoStore, c: Context) {
    c.json(StatusOK, store.list())
}

fun getTodo(store: TodoStore, c: Context) {
    val id = idOf(c) ?: return fail(c, StatusBadRequest, "bad id")
    when (val found = store.get(id)) {
        is Lookup.Found -> c.json(StatusOK, found.todo)
        Lookup.Missing -> fail(c, StatusNotFound, "todo $id not found")
        is Lookup.Failed -> fail(c, StatusInternalServerError, found.message)
    }
}

fun createTodo(store: TodoStore, c: Context) {
    val body = CreateRequest()
    if (c.shouldBindJSONResult(body).isFailure || body.title.isEmpty()) {
        return fail(c, StatusBadRequest, "title is required")
    }
    c.json(StatusCreated, store.create(body.title))
}

fun patchTodo(store: TodoStore, c: Context) {
    val id = idOf(c) ?: return fail(c, StatusBadRequest, "bad id")
    val patch = TodoPatch()
    if (c.shouldBindJSONResult(patch).isFailure) return fail(c, StatusBadRequest, "bad body")
    val done = patch.done ?: return fail(c, StatusBadRequest, "done is required")
    if (!store.setDone(id, done)) return fail(c, StatusNotFound, "todo $id not found")
    getTodo(store, c)
}

fun deleteTodo(store: TodoStore, c: Context) {
    val id = idOf(c) ?: return fail(c, StatusBadRequest, "bad id")
    if (!store.delete(id)) return fail(c, StatusNotFound, "todo $id not found")
    c.status(StatusNoContent)
}

/** `GET /todos/:id/xml`: a Kotlin-built `gin.H` answered as XML (Q186: `encoding/xml` encodes a map only through `gin.H.MarshalXML`). */
fun xmlSummary(store: TodoStore, c: Context) {
    val id = idOf(c) ?: return fail(c, StatusBadRequest, "bad id")
    val found = store.get(id) as? Lookup.Found ?: return fail(c, StatusNotFound, "todo $id not found")
    val summary: H = mapOf("title" to found.todo.title, "done" to found.todo.done)
    c.xml(StatusOK, summary)
}
