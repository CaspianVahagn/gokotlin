package app.model

import gokotlin.GoTags

/** A row of the `todos` table; the JSON form is the body of the REST API. */
@GoTags("json")
data class Todo(
    val id: Long,
    val title: String,
    val done: Boolean,
)

/** The body of `POST /todos`. */
@GoTags("json")
class CreateRequest(
    var title: String = "",
)

/** The body of `PATCH /todos/:id`; `done` is absent (null) when the client leaves it out. */
@GoTags("json")
class TodoPatch(
    var done: Boolean? = null,
)
