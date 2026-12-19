import go.database.sql.*
import go.time.Time
import gokotlin.sql.*

// P-400 (Q980): queryValue of a Go struct (Time) is scanned through a pointer, so a NULL leaves nil: a non-null T turns it into a scan error, T? keeps the null.
// Compile-and-shape only; the behaviour runs in tests/e2e/sql_dsl.
fun count(db: DB): Long = db.queryValue<Long>("SELECT count(*) FROM run")

fun qty(db: DB): Long? = db.queryValue<Long?>("SELECT qty FROM run WHERE id = 1")

fun created(db: DB): Time = db.queryValue<Time>("SELECT created FROM run WHERE id = 1")

fun createdOrNull(db: DB): Time? = db.queryValue<Time?>("SELECT created FROM run WHERE id = 1")

fun maybe(tx: Tx): Time? = tx.queryValueOrNull<Time>("SELECT created FROM run WHERE id = 2")

fun main() {
    println("shape only")
}
