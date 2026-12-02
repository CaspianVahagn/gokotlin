package app.model

import gokotlin.GoTag

/** What a store operation answers: the todo, nothing found, or a failure of the database. */
sealed interface Lookup

class Found(val todo: Todo) : Lookup

class Missing : Lookup

class Failed(val message: String) : Lookup

/** The JSON body of an error answer. */
class ApiError(
    @GoTag("json:\"error\"") val error: String,
)
