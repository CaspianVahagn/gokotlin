package app.store

import go.database.sql.*

const val CREATE_TODOS = "CREATE TABLE IF NOT EXISTS todos (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, done INTEGER NOT NULL DEFAULT 0)"

/** Opens the database; the `sqlite` driver is registered by the Go package modernc.org/sqlite. */
fun openDb(path: String): DB {
    val db = open("sqlite", path)!!
    db.setMaxOpenConns(1)   // an in-memory database lives in one connection
    return db
}

fun migrate(db: DB) {
    db.exec(CREATE_TODOS)
}
