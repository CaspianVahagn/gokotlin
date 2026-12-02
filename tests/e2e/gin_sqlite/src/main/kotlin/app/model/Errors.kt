package app.model

/**
 * What a store operation answers: the todo, nothing found, or a failure of the database.
 * `Missing` is a class: an `object` that extends a sealed class is P-16.
 */
sealed class Lookup {
    class Found(val todo: Todo) : Lookup()

    class Missing : Lookup()

    class Failed(val message: String) : Lookup()
}
