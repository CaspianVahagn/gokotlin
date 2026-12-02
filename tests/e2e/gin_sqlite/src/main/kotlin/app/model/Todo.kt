package app.model

import gokotlin.GoTag

/** A row of the `todos` table; the JSON form is the body of the REST API. */
data class Todo(
    @GoTag("json:\"id\"") val id: Long,
    @GoTag("json:\"title\"") val title: String,
    @GoTag("json:\"done\"") val done: Boolean,
)

/** The body of `POST /todos`. */
class CreateRequest(
    @GoTag("json:\"title\"") var title: String = "",
)

/** The body of `PATCH /todos/:id`; `done` is absent (null) when the client leaves it out. */
class TodoPatch(
    @GoTag("json:\"done\"") var done: Boolean? = null,
)
