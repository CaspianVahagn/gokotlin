package app

import app.store.*
import app.web.newRouter
import go.os.*

fun main() {
    val path = lookupEnv("DB_PATH")
    val port = lookupEnv("PORT")
    val db = openDb(if (path.second) path.first else ":memory:")
    migrate(db)
    newRouter(TodoStore(db)).run(":" + (if (port.second) port.first else "8080"))
}
