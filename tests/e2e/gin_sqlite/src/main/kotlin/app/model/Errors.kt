package app.model

/**
 * What a store operation answers: the todo, nothing found, or a failure of the database.
 */
sealed class Lookup {
    class Found(val todo: Todo) : Lookup()

    data object Missing : Lookup()

    class Failed(val message: String) : Lookup()
}
