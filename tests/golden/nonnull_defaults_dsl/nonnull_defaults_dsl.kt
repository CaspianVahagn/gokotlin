// P-278: slog and database/sql results that Go documents (or guarantees) to be non-nil need no `!!`
import go.context.Context
import go.database.sql.Conn
import go.database.sql.DB
import go.database.sql.Row
import go.database.sql.Tx
import go.log.slog.Attr
import go.log.slog.HandlerOptions
import go.log.slog.Logger
import go.log.slog.info
import go.log.slog.new as newLogger
import go.log.slog.newJSONHandler
import go.log.slog.newTextHandler
import go.os.stdout

// log/slog: the logger and both handlers are non-null; a handler without the time keeps the output the same on every run
fun logger(json: Boolean): Logger {
    val opts = HandlerOptions()
    opts.replaceAttr = { _, a -> if (a.key == "time") Attr() else a }
    return if (json) newLogger(newJSONHandler(stdout, opts)) else newLogger(newTextHandler(stdout, opts))
}

// database/sql: compiled, not run (there is no driver and no database): BeginTx and QueryRow* in every form
fun rows(db: DB, conn: Conn, tx: Tx, ctx: Context): List<Row> =
    listOf(db.queryRow("select 1"), db.queryRowContext(ctx, "select 1"), tx.queryRow("select 1"), tx.queryRowContext(ctx, "select 1"), conn.queryRowContext(ctx, "select 1"))

fun begin(db: DB, conn: Conn, ctx: Context): List<Tx> = listOf(db.beginTx(ctx, null), conn.beginTx(ctx, null))

fun main() {
    logger(false).info("text", "k", "v")
    logger(true).info("json", "k", "v")
}
