package app.store

import app.model.*
import go.database.sql.*
import go.errors.`is`

class TodoStore(private val db: DB) {
    fun create(title: String): Todo {
        val res = db.exec("INSERT INTO todos (title) VALUES (?)", title)!!
        return Todo(res.lastInsertId(), title, false)
    }

    fun list(): List<Todo> {
        val out = mutableListOf<Todo>()
        val rows = db.query("SELECT id, title, done FROM todos ORDER BY id")!!
        defer { rows.close() }
        while (rows.next()) {
            var id = 0L
            var title = ""
            var done = false
            rows.scan(ptr(id), ptr(title), ptr(done))
            out.add(Todo(id, title, done))
        }
        return out
    }

    fun get(id: Long): Lookup {
        var title = ""
        var done = false
        try {
            db.queryRow("SELECT title, done FROM todos WHERE id = ?", id)!!.scan(ptr(title), ptr(done))
        } catch (e: GoError) {
            if (`is`(e, errNoRows)) return Lookup.Missing()
            return Lookup.Failed(e.message ?: "database error")
        }
        return Lookup.Found(Todo(id, title, done))
    }

    fun setDone(id: Long, done: Boolean): Boolean {
        val res = db.exec("UPDATE todos SET done = ? WHERE id = ?", done, id)!!
        return res.rowsAffected() > 0
    }

    fun delete(id: Long): Boolean {
        val res = db.exec("DELETE FROM todos WHERE id = ?", id)!!
        return res.rowsAffected() > 0
    }
}
