import go.context.Context
import go.database.sql.*
import gokotlin.sql.*

// P-407: readTransaction (BeginTx with ReadOnly) and the warning for a transaction whose block provably runs a single statement (.warn).
// Compile-and-shape only (no driver in a golden); the behaviour runs in tests/e2e/sql_dsl.
const val COUNT = "SELECT count(*) FROM item"

class Queries(val tx: Tx) {
    fun insert(name: String) = tx.exec("INSERT INTO item (name) VALUES (?)", name)
}

fun helper(tx: Tx, name: String) = tx.exec("INSERT INTO item (name) VALUES (?)", name)

// ---- warned: one statement on the Tx, nothing else reads it

fun oneExec(db: DB, name: String) = db.transaction {
    exec("INSERT INTO item (name) VALUES (?)", name)
}

fun oneExecUnit(db: DB) {
    db.transaction {
        exec("DELETE FROM item;")
    }
    println("deleted")
}

fun oneRead(db: DB): Long = db.readTransaction {
    queryValue<Long>(COUNT)
}

fun oneReadAll(ctx: Context, db: DB): List<String> = db.readTransaction(ctx) {
    queryAll(ctx, "SELECT name FROM item WHERE qty > ?", 0) {
        var n = ""
        scan(ptr(n))
        n
    }
}

fun oneOnConn(ctx: Context, conn: Conn) {
    conn.readTransaction(ctx) {
        forEachRow(ctx, "SELECT name FROM item") {
            var n = ""
            scan(ptr(n))
            println(n)
        }
    }
    conn.transaction(ctx, null) {
        execContext(ctx, "UPDATE item SET qty = 0")
    }
}

fun oneLabeledReturn(db: DB): String? = db.transaction {
    return@transaction queryFirstOrNull("SELECT name FROM item WHERE id = 1") {
        var n = ""
        scan(ptr(n))
        n
    }
}

// a transaction in an inline function: one warning, at the function
inline fun inlined(db: DB, crossinline log: () -> Unit) {
    log()
    db.transaction { exec("DELETE FROM item") }
}

fun callsInlined(db: DB) = inlined(db) { println("inlined") }

// ---- not warned

fun twoStatements(db: DB, a: String, b: String) = db.transaction {
    exec("INSERT INTO item (name) VALUES (?)", a)
    exec("INSERT INTO item (name) VALUES (?)", b)
}

fun readTwice(db: DB): Long = db.readTransaction {
    queryValue<Long>(COUNT) + queryValue<Long>("SELECT count(*) FROM other")
}

fun loop(db: DB, names: List<String>) = db.transaction {
    for (n in names) exec("INSERT INTO item (name) VALUES (?)", n)
}

fun branch(db: DB, name: String?) = db.transaction {
    if (name != null) exec("INSERT INTO item (name) VALUES (?)", name)
}

fun viaHelper(db: DB, name: String) = db.transaction {
    helper(this, name)
}

fun viaWrapper(db: DB, name: String) = db.transaction {
    Queries(this).insert(name)
}

fun txInRowLambda(db: DB) = db.transaction {
    forEachRow("SELECT id FROM item") {
        var id = 0L
        scan(ptr(id))
        this@transaction.exec("UPDATE item SET qty = qty + 1 WHERE id = ?", id)
    }
}

fun severalInText(db: DB) = db.transaction {
    exec("INSERT INTO item (name) VALUES ('a'); INSERT INTO item (name) VALUES ('b')")
}

fun computedText(db: DB, table: String) = db.transaction {
    exec("DELETE FROM $table")
}

fun rowsOutliveTheCall(db: DB): Rows = db.readTransaction {
    query("SELECT name FROM item")
}

// the inner block runs one statement, but on the outer transaction; the outer block is one call that is no statement
fun nestedOuterTx(db: DB) = db.transaction outer@{
    db.transaction {
        this@outer.exec("DELETE FROM item")
    }
}

fun blockValue(db: DB, block: Tx.() -> Unit) = db.transaction(block)

fun tryAround(db: DB) = db.transaction {
    try {
        exec("DELETE FROM item")
    } catch (e: GoError) {
        null
    }
}

fun main() {
    println("sql_transaction_single_statement")
}
