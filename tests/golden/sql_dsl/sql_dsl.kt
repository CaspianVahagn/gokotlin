import go.context.Context
import go.database.sql.*
import gokotlin.sql.*

// P-279: gokotlin.sql reads. Compile-and-shape only (no driver in a golden); the behaviour runs in tests/e2e/sql_dsl.
class Run(val id: Long, val agent: Long?, val status: String)

// The query ends the function: the rows are closed by a `defer rows.Close()` (P-248 tail shape).
fun runs(db: DB, repoId: Long): List<Run> =
    db.queryAll("SELECT id, agent, status FROM run WHERE repo_id = ?", repoId) {
        var id = 0L
        var agent: Long? = null
        var status = ""
        scan(ptr(id), ptr(agent), ptr(status))
        Run(id, agent, status)
    }

fun firstOrNull(db: DB, id: Long): String? =
    db.queryFirstOrNull("SELECT status FROM run WHERE id = ?", id) {
        var status = ""
        scan(ptr(status))
        status
    }

fun first(tx: Tx, id: Long): String =
    tx.queryFirst("SELECT status FROM run WHERE id = ?", id) {
        var status = ""
        scan(ptr(status))
        status
    }

fun printAll(ctx: Context, db: DB) {
    db.forEachRow(ctx, "SELECT id FROM run") {
        var id = 0L
        scan(ptr(id))
        println(id)
    }
    println("done")
}

// P-280: the transaction ends the function: `defer tx.Rollback()` after Begin, `tx.Commit()` checked (P-248 tail shape).
fun transfer(ctx: Context, db: DB, from: Long, to: Long, cents: Long) = db.transaction(ctx) {
    execContext(ctx, "UPDATE accounts SET balance = balance - ? WHERE id = ?", cents, from)
    execContext(ctx, "UPDATE accounts SET balance = balance + ? WHERE id = ?", cents, to)
}

// The transaction does not end the function: a func literal around the block; the options go to BeginTx.
fun reset(ctx: Context, db: DB, opts: TxOptions?): Long {
    db.transaction(ctx, opts) {
        execContext(ctx, "DELETE FROM accounts")
    }
    return db.queryFirst(ctx, "SELECT count(*) FROM accounts") {
        var c = 0L
        scan(ptr(c))
        c
    }
}

// Conn: the ctx form with options, without a result; BeginTx on the connection.
fun onConn(ctx: Context, conn: Conn) {
    conn.transaction(ctx) {
        execContext(ctx, "UPDATE accounts SET balance = 0")
    }
    println("done")
}

fun missing(e: GoError): Boolean = e.isNoRows

fun main() {
    println("sql_dsl")
}
