// gokt-ext-go: database/sql context errors
//
// P-280: `transaction { }` on DB, ctx form with TxOptions on DB and Conn: `defer tx.Rollback()` after Begin, `tx.Commit()` checked, no done flag.
// P-407: `readTransaction { }` (DB, ctx form on DB and Conn): `BeginTx` with `ReadOnly: true`; the single-statement warning is the compiler's (SingleStatementTransactions).
// P-279 (ADR-0038, spec 08 section 1): reads over `database/sql`. A compiler-shipped extension source: every declaration is `inline`, so it emits no Go of its own.
// `queryAll` / `queryFirst` / `queryFirstOrNull` / `forEachRow` are `db.Query(sql, args...)` + a `for rows.Next()` loop + `rows.Err()`; the rows are closed in a `finally`
// (a release only: its error is dropped, spec 08 0.2). Row mapping stays explicit: `mapRow` is a lambda with `Rows` as receiver that calls `scan(ptr(x), ...)`, so a nullable
// column is a Kotlin nullable (`var agent: Long? = null; scan(ptr(agent))`, `database/sql` sets it to nil on NULL). No `catch` of `ErrNoRows` wraps the user's block.
@file:Suppress("NOTHING_TO_INLINE")

package gokotlin.sql

import go.context.Context
import go.database.sql.*
import go.errors.`is`
import go.errors.new as errorsNew

/** `errors.Is(this, sql.ErrNoRows)`: true for the error [queryFirst] throws when there is no row (and for a `QueryRow(..).Scan(..)` that found none). */
inline val GoError.isNoRows: Boolean get() = `is`(this, errNoRows)

/** The value a `queryValue` scan produced. A Go struct `T` (`Time`) is scanned through a pointer, so `database/sql` sets it to nil on a NULL instead of failing like it does for a number: that is the same scan error for a non-null `T` (Q980); a nullable `T` (its zero value is null) keeps the null. For a number, `String` ... the test is false and Go emits nothing. */
inline fun <reified T> scannedValue(v: T): T {
    if (v == null) {
        val zero = zeroValue<T>()
        if (zero != null) errorsNew("sql: Scan error on column index 0: converting NULL to a non-null value is unsupported")
    }
    return v
}

// ---- DB

/** Runs the query and maps every row with [mapRow] (`rows.Scan(&a, &b)`); closes the rows and throws `rows.Err()`. Streaming without a list: [forEachRow]. */
inline fun <T> DB.queryAll(sql: String, vararg args: Any?, mapRow: Rows.() -> T): List<T> {
    val rows = query(sql, *args)
    val out = mutableListOf<T>()
    return try {
        while (rows.next()) out.add(rows.mapRow())
        gokotlin.internal.checkGoError(rows.err())
        out
    } finally {
        rows.closeResult()
    }
}

/** Maps the first row, or returns null when there is none (a normal absence, never a failure); the other rows are not read. */
inline fun <T : Any> DB.queryFirstOrNull(sql: String, vararg args: Any?, mapRow: Rows.() -> T): T? {
    val rows = query(sql, *args)
    return try {
        if (rows.next()) {
            rows.mapRow()
        } else {
            gokotlin.internal.checkGoError(rows.err())
            null
        }
    } finally {
        rows.closeResult()
    }
}

/** Maps the first row; throws the Go `sql.ErrNoRows` (`e.isNoRows` is true) when there is none. */
inline fun <T : Any> DB.queryFirst(sql: String, vararg args: Any?, mapRow: Rows.() -> T): T {
    val rows = query(sql, *args)
    return try {
        if (rows.next()) {
            rows.mapRow()
        } else {
            gokotlin.internal.checkGoError(rows.err())
            throw errNoRows!!
        }
    } finally {
        rows.closeResult()
    }
}

/** Calls [onRow] for every row while the rows are open (streaming, no list); closes the rows and throws `rows.Err()`. */
inline fun DB.forEachRow(sql: String, vararg args: Any?, onRow: Rows.() -> Unit) {
    val rows = query(sql, *args)
    try {
        while (rows.next()) rows.onRow()
        gokotlin.internal.checkGoError(rows.err())
    } finally {
        rows.closeResult()
    }
}

// ---- DB (ctx forms)

/** ctx-form: `QueryContext`. Runs the query and maps every row with [mapRow] (`rows.Scan(&a, &b)`); closes the rows and throws `rows.Err()`. Streaming without a list: [forEachRow]. */
inline fun <T> DB.queryAll(ctx: Context, sql: String, vararg args: Any?, mapRow: Rows.() -> T): List<T> {
    val rows = queryContext(ctx, sql, *args)
    val out = mutableListOf<T>()
    return try {
        while (rows.next()) out.add(rows.mapRow())
        gokotlin.internal.checkGoError(rows.err())
        out
    } finally {
        rows.closeResult()
    }
}

/** ctx-form: `QueryContext`. Maps the first row, or returns null when there is none (a normal absence, never a failure); the other rows are not read. */
inline fun <T : Any> DB.queryFirstOrNull(ctx: Context, sql: String, vararg args: Any?, mapRow: Rows.() -> T): T? {
    val rows = queryContext(ctx, sql, *args)
    return try {
        if (rows.next()) {
            rows.mapRow()
        } else {
            gokotlin.internal.checkGoError(rows.err())
            null
        }
    } finally {
        rows.closeResult()
    }
}

/** ctx-form: `QueryContext`. Maps the first row; throws the Go `sql.ErrNoRows` (`e.isNoRows` is true) when there is none. */
inline fun <T : Any> DB.queryFirst(ctx: Context, sql: String, vararg args: Any?, mapRow: Rows.() -> T): T {
    val rows = queryContext(ctx, sql, *args)
    return try {
        if (rows.next()) {
            rows.mapRow()
        } else {
            gokotlin.internal.checkGoError(rows.err())
            throw errNoRows!!
        }
    } finally {
        rows.closeResult()
    }
}

/** ctx-form: `QueryContext`. Calls [onRow] for every row while the rows are open (streaming, no list); closes the rows and throws `rows.Err()`. */
inline fun DB.forEachRow(ctx: Context, sql: String, vararg args: Any?, onRow: Rows.() -> Unit) {
    val rows = queryContext(ctx, sql, *args)
    try {
        while (rows.next()) rows.onRow()
        gokotlin.internal.checkGoError(rows.err())
    } finally {
        rows.closeResult()
    }
}

/** `QueryRow(sql, args...).Scan(&v)`: the single value of the first row (`queryValue<Long>("select count(*) from t")`); [T] is a Go scannable type (numbers, `String`, `Boolean`, `ByteArray`, `Time`), nullable for a column that may be NULL (`queryValue<Long?>`: a NULL into a non-null `T` is a scan error, a `GoError`, also for a Go struct such as `Time`). Throws the Go `sql.ErrNoRows` (`e.isNoRows`) when there is no row. A class `T` is rejected: scan with [queryFirst]. */
inline fun <reified T> DB.queryValue(sql: String, vararg args: Any?): T {
    var v = zeroValue<T>()
    queryRow(sql, *args).scan(ptr(v))
    return scannedValue(v)
}

/** The single value of the first row like [queryValue], or null when there is no row (no `catch` of `ErrNoRows`: the rows are read as in [queryFirstOrNull]); a NULL value is a scan error (also for a Go struct `T` such as `Time`), use `queryValue<T?>` to tell the two apart. */
inline fun <reified T : Any> DB.queryValueOrNull(sql: String, vararg args: Any?): T? {
    val rows = query(sql, *args)
    return try {
        if (rows.next()) {
            var v = zeroValue<T>()
            rows.scan(ptr(v))
            scannedValue(v)
        } else {
            gokotlin.internal.checkGoError(rows.err())
            null
        }
    } finally {
        rows.closeResult()
    }
}

/** ctx-form: `QueryRowContext`. `QueryRow(sql, args...).Scan(&v)`: the single value of the first row (`queryValue<Long>("select count(*) from t")`); [T] is a Go scannable type (numbers, `String`, `Boolean`, `ByteArray`, `Time`), nullable for a column that may be NULL (`queryValue<Long?>`: a NULL into a non-null `T` is a scan error, a `GoError`, also for a Go struct such as `Time`). Throws the Go `sql.ErrNoRows` (`e.isNoRows`) when there is no row. A class `T` is rejected: scan with [queryFirst]. */
inline fun <reified T> DB.queryValue(ctx: Context, sql: String, vararg args: Any?): T {
    var v = zeroValue<T>()
    queryRowContext(ctx, sql, *args).scan(ptr(v))
    return scannedValue(v)
}

/** ctx-form: `QueryContext`. The single value of the first row like [queryValue], or null when there is no row (no `catch` of `ErrNoRows`: the rows are read as in [queryFirstOrNull]); a NULL value is a scan error (also for a Go struct `T` such as `Time`), use `queryValue<T?>` to tell the two apart. */
inline fun <reified T : Any> DB.queryValueOrNull(ctx: Context, sql: String, vararg args: Any?): T? {
    val rows = queryContext(ctx, sql, *args)
    return try {
        if (rows.next()) {
            var v = zeroValue<T>()
            rows.scan(ptr(v))
            scannedValue(v)
        } else {
            gokotlin.internal.checkGoError(rows.err())
            null
        }
    } finally {
        rows.closeResult()
    }
}

// ---- Tx

/** Runs the query and maps every row with [mapRow] (`rows.Scan(&a, &b)`); closes the rows and throws `rows.Err()`. Streaming without a list: [forEachRow]. */
inline fun <T> Tx.queryAll(sql: String, vararg args: Any?, mapRow: Rows.() -> T): List<T> {
    val rows = query(sql, *args)
    val out = mutableListOf<T>()
    return try {
        while (rows.next()) out.add(rows.mapRow())
        gokotlin.internal.checkGoError(rows.err())
        out
    } finally {
        rows.closeResult()
    }
}

/** Maps the first row, or returns null when there is none (a normal absence, never a failure); the other rows are not read. */
inline fun <T : Any> Tx.queryFirstOrNull(sql: String, vararg args: Any?, mapRow: Rows.() -> T): T? {
    val rows = query(sql, *args)
    return try {
        if (rows.next()) {
            rows.mapRow()
        } else {
            gokotlin.internal.checkGoError(rows.err())
            null
        }
    } finally {
        rows.closeResult()
    }
}

/** Maps the first row; throws the Go `sql.ErrNoRows` (`e.isNoRows` is true) when there is none. */
inline fun <T : Any> Tx.queryFirst(sql: String, vararg args: Any?, mapRow: Rows.() -> T): T {
    val rows = query(sql, *args)
    return try {
        if (rows.next()) {
            rows.mapRow()
        } else {
            gokotlin.internal.checkGoError(rows.err())
            throw errNoRows!!
        }
    } finally {
        rows.closeResult()
    }
}

/** Calls [onRow] for every row while the rows are open (streaming, no list); closes the rows and throws `rows.Err()`. */
inline fun Tx.forEachRow(sql: String, vararg args: Any?, onRow: Rows.() -> Unit) {
    val rows = query(sql, *args)
    try {
        while (rows.next()) rows.onRow()
        gokotlin.internal.checkGoError(rows.err())
    } finally {
        rows.closeResult()
    }
}

// ---- Tx (ctx forms)

/** ctx-form: `QueryContext`. Runs the query and maps every row with [mapRow] (`rows.Scan(&a, &b)`); closes the rows and throws `rows.Err()`. Streaming without a list: [forEachRow]. */
inline fun <T> Tx.queryAll(ctx: Context, sql: String, vararg args: Any?, mapRow: Rows.() -> T): List<T> {
    val rows = queryContext(ctx, sql, *args)
    val out = mutableListOf<T>()
    return try {
        while (rows.next()) out.add(rows.mapRow())
        gokotlin.internal.checkGoError(rows.err())
        out
    } finally {
        rows.closeResult()
    }
}

/** ctx-form: `QueryContext`. Maps the first row, or returns null when there is none (a normal absence, never a failure); the other rows are not read. */
inline fun <T : Any> Tx.queryFirstOrNull(ctx: Context, sql: String, vararg args: Any?, mapRow: Rows.() -> T): T? {
    val rows = queryContext(ctx, sql, *args)
    return try {
        if (rows.next()) {
            rows.mapRow()
        } else {
            gokotlin.internal.checkGoError(rows.err())
            null
        }
    } finally {
        rows.closeResult()
    }
}

/** ctx-form: `QueryContext`. Maps the first row; throws the Go `sql.ErrNoRows` (`e.isNoRows` is true) when there is none. */
inline fun <T : Any> Tx.queryFirst(ctx: Context, sql: String, vararg args: Any?, mapRow: Rows.() -> T): T {
    val rows = queryContext(ctx, sql, *args)
    return try {
        if (rows.next()) {
            rows.mapRow()
        } else {
            gokotlin.internal.checkGoError(rows.err())
            throw errNoRows!!
        }
    } finally {
        rows.closeResult()
    }
}

/** ctx-form: `QueryContext`. Calls [onRow] for every row while the rows are open (streaming, no list); closes the rows and throws `rows.Err()`. */
inline fun Tx.forEachRow(ctx: Context, sql: String, vararg args: Any?, onRow: Rows.() -> Unit) {
    val rows = queryContext(ctx, sql, *args)
    try {
        while (rows.next()) rows.onRow()
        gokotlin.internal.checkGoError(rows.err())
    } finally {
        rows.closeResult()
    }
}

/** `QueryRow(sql, args...).Scan(&v)`: the single value of the first row (`queryValue<Long>("select count(*) from t")`); [T] is a Go scannable type (numbers, `String`, `Boolean`, `ByteArray`, `Time`), nullable for a column that may be NULL (`queryValue<Long?>`: a NULL into a non-null `T` is a scan error, a `GoError`, also for a Go struct such as `Time`). Throws the Go `sql.ErrNoRows` (`e.isNoRows`) when there is no row. A class `T` is rejected: scan with [queryFirst]. */
inline fun <reified T> Tx.queryValue(sql: String, vararg args: Any?): T {
    var v = zeroValue<T>()
    queryRow(sql, *args).scan(ptr(v))
    return scannedValue(v)
}

/** The single value of the first row like [queryValue], or null when there is no row (no `catch` of `ErrNoRows`: the rows are read as in [queryFirstOrNull]); a NULL value is a scan error (also for a Go struct `T` such as `Time`), use `queryValue<T?>` to tell the two apart. */
inline fun <reified T : Any> Tx.queryValueOrNull(sql: String, vararg args: Any?): T? {
    val rows = query(sql, *args)
    return try {
        if (rows.next()) {
            var v = zeroValue<T>()
            rows.scan(ptr(v))
            scannedValue(v)
        } else {
            gokotlin.internal.checkGoError(rows.err())
            null
        }
    } finally {
        rows.closeResult()
    }
}

/** ctx-form: `QueryRowContext`. `QueryRow(sql, args...).Scan(&v)`: the single value of the first row (`queryValue<Long>("select count(*) from t")`); [T] is a Go scannable type (numbers, `String`, `Boolean`, `ByteArray`, `Time`), nullable for a column that may be NULL (`queryValue<Long?>`: a NULL into a non-null `T` is a scan error, a `GoError`, also for a Go struct such as `Time`). Throws the Go `sql.ErrNoRows` (`e.isNoRows`) when there is no row. A class `T` is rejected: scan with [queryFirst]. */
inline fun <reified T> Tx.queryValue(ctx: Context, sql: String, vararg args: Any?): T {
    var v = zeroValue<T>()
    queryRowContext(ctx, sql, *args).scan(ptr(v))
    return scannedValue(v)
}

/** ctx-form: `QueryContext`. The single value of the first row like [queryValue], or null when there is no row (no `catch` of `ErrNoRows`: the rows are read as in [queryFirstOrNull]); a NULL value is a scan error (also for a Go struct `T` such as `Time`), use `queryValue<T?>` to tell the two apart. */
inline fun <reified T : Any> Tx.queryValueOrNull(ctx: Context, sql: String, vararg args: Any?): T? {
    val rows = queryContext(ctx, sql, *args)
    return try {
        if (rows.next()) {
            var v = zeroValue<T>()
            rows.scan(ptr(v))
            scannedValue(v)
        } else {
            gokotlin.internal.checkGoError(rows.err())
            null
        }
    } finally {
        rows.closeResult()
    }
}

// ---- Conn (ctx forms)

/** ctx-form: `QueryContext`. Runs the query and maps every row with [mapRow] (`rows.Scan(&a, &b)`); closes the rows and throws `rows.Err()`. Streaming without a list: [forEachRow]. */
inline fun <T> Conn.queryAll(ctx: Context, sql: String, vararg args: Any?, mapRow: Rows.() -> T): List<T> {
    val rows = queryContext(ctx, sql, *args)
    val out = mutableListOf<T>()
    return try {
        while (rows.next()) out.add(rows.mapRow())
        gokotlin.internal.checkGoError(rows.err())
        out
    } finally {
        rows.closeResult()
    }
}

/** ctx-form: `QueryContext`. Maps the first row, or returns null when there is none (a normal absence, never a failure); the other rows are not read. */
inline fun <T : Any> Conn.queryFirstOrNull(ctx: Context, sql: String, vararg args: Any?, mapRow: Rows.() -> T): T? {
    val rows = queryContext(ctx, sql, *args)
    return try {
        if (rows.next()) {
            rows.mapRow()
        } else {
            gokotlin.internal.checkGoError(rows.err())
            null
        }
    } finally {
        rows.closeResult()
    }
}

/** ctx-form: `QueryContext`. Maps the first row; throws the Go `sql.ErrNoRows` (`e.isNoRows` is true) when there is none. */
inline fun <T : Any> Conn.queryFirst(ctx: Context, sql: String, vararg args: Any?, mapRow: Rows.() -> T): T {
    val rows = queryContext(ctx, sql, *args)
    return try {
        if (rows.next()) {
            rows.mapRow()
        } else {
            gokotlin.internal.checkGoError(rows.err())
            throw errNoRows!!
        }
    } finally {
        rows.closeResult()
    }
}

/** ctx-form: `QueryContext`. Calls [onRow] for every row while the rows are open (streaming, no list); closes the rows and throws `rows.Err()`. */
inline fun Conn.forEachRow(ctx: Context, sql: String, vararg args: Any?, onRow: Rows.() -> Unit) {
    val rows = queryContext(ctx, sql, *args)
    try {
        while (rows.next()) rows.onRow()
        gokotlin.internal.checkGoError(rows.err())
    } finally {
        rows.closeResult()
    }
}

/** ctx-form: `QueryRowContext`. `QueryRow(sql, args...).Scan(&v)`: the single value of the first row (`queryValue<Long>("select count(*) from t")`); [T] is a Go scannable type (numbers, `String`, `Boolean`, `ByteArray`, `Time`), nullable for a column that may be NULL (`queryValue<Long?>`: a NULL into a non-null `T` is a scan error, a `GoError`, also for a Go struct such as `Time`). Throws the Go `sql.ErrNoRows` (`e.isNoRows`) when there is no row. A class `T` is rejected: scan with [queryFirst]. */
inline fun <reified T> Conn.queryValue(ctx: Context, sql: String, vararg args: Any?): T {
    var v = zeroValue<T>()
    queryRowContext(ctx, sql, *args).scan(ptr(v))
    return scannedValue(v)
}

/** ctx-form: `QueryContext`. The single value of the first row like [queryValue], or null when there is no row (no `catch` of `ErrNoRows`: the rows are read as in [queryFirstOrNull]); a NULL value is a scan error (also for a Go struct `T` such as `Time`), use `queryValue<T?>` to tell the two apart. */
inline fun <reified T : Any> Conn.queryValueOrNull(ctx: Context, sql: String, vararg args: Any?): T? {
    val rows = queryContext(ctx, sql, *args)
    return try {
        if (rows.next()) {
            var v = zeroValue<T>()
            rows.scan(ptr(v))
            scannedValue(v)
        } else {
            gokotlin.internal.checkGoError(rows.err())
            null
        }
    } finally {
        rows.closeResult()
    }
}

// ---- transaction (P-280)

/** `Begin()`. Runs [block] in a transaction: commits when it ends normally; rolls back on an exception, a non-local `return` out of the block and a failed commit. The rollback is a release (its error is dropped, `ErrTxDone` after a commit). */
inline fun <T> DB.transaction(block: Tx.() -> T): T {
    val tx = begin()
    return try {
        val result = tx.block()
        tx.commit()
        result
    } finally {
        tx.rollbackResult()
    }
}

/** ctx-form without options: `BeginTx(ctx, nil)` (a separate overload, so no default-argument temporary is generated). Otherwise as [transaction] with [TxOptions]. */
inline fun <T> DB.transaction(ctx: Context, block: Tx.() -> T): T {
    val tx = beginTx(ctx, null)
    return try {
        val result = tx.block()
        tx.commit()
        result
    } finally {
        tx.rollbackResult()
    }
}

/** ctx-form: `BeginTx(ctx, opts)`. Runs [block] in a transaction: commits when it ends normally; rolls back on an exception, a non-local `return` out of the block and a failed commit. The rollback is a release (its error is dropped, `ErrTxDone` after a commit). */
inline fun <T> DB.transaction(ctx: Context, opts: TxOptions?, block: Tx.() -> T): T {
    val tx = beginTx(ctx, opts)
    return try {
        val result = tx.block()
        tx.commit()
        result
    } finally {
        tx.rollbackResult()
    }
}

/** ctx-form without options: `BeginTx(ctx, nil)` (a separate overload, so no default-argument temporary is generated). Otherwise as [transaction] with [TxOptions]. */
inline fun <T> Conn.transaction(ctx: Context, block: Tx.() -> T): T {
    val tx = beginTx(ctx, null)
    return try {
        val result = tx.block()
        tx.commit()
        result
    } finally {
        tx.rollbackResult()
    }
}

/** ctx-form: `BeginTx(ctx, opts)`. Runs [block] in a transaction: commits when it ends normally; rolls back on an exception, a non-local `return` out of the block and a failed commit. The rollback is a release (its error is dropped, `ErrTxDone` after a commit). */
inline fun <T> Conn.transaction(ctx: Context, opts: TxOptions?, block: Tx.() -> T): T {
    val tx = beginTx(ctx, opts)
    return try {
        val result = tx.block()
        tx.commit()
        result
    } finally {
        tx.rollbackResult()
    }
}

// ---- read-only transaction (P-407)

/**
 * `BeginTx(context.Background(), &sql.TxOptions{ReadOnly: true})`: a transaction that only reads; otherwise as [transaction] (commit at the end, rollback on an exception, a
 * non-local `return` and a failed commit). What `ReadOnly` does is the driver's: PostgreSQL and MySQL start a read-only transaction, so a write inside is the driver's error;
 * modernc.org/sqlite (v1.60.1) and mattn/go-sqlite3 (v1.14.55) ignore the option (a write inside is committed; modernc only leaves out its `_txlock` begin mode): use `?_query_only=1`
 * on a read pool there.
 * The point is a consistent snapshot of several reads, not a rollback.
 */
inline fun <T> DB.readTransaction(block: Tx.() -> T): T {
    val opts = TxOptions()
    opts.readOnly = true
    val tx = beginTx(go.context.background(), opts)
    return try {
        val result = tx.block()
        tx.commit()
        result
    } finally {
        tx.rollbackResult()
    }
}

/** ctx-form: `BeginTx(ctx, &sql.TxOptions{ReadOnly: true})`. Otherwise as [readTransaction] without `ctx`. */
inline fun <T> DB.readTransaction(ctx: Context, block: Tx.() -> T): T {
    val opts = TxOptions()
    opts.readOnly = true
    val tx = beginTx(ctx, opts)
    return try {
        val result = tx.block()
        tx.commit()
        result
    } finally {
        tx.rollbackResult()
    }
}

/** ctx-form on a connection: `BeginTx(ctx, &sql.TxOptions{ReadOnly: true})`. Otherwise as [readTransaction] on [DB]. */
inline fun <T> Conn.readTransaction(ctx: Context, block: Tx.() -> T): T {
    val opts = TxOptions()
    opts.readOnly = true
    val tx = beginTx(ctx, opts)
    return try {
        val result = tx.block()
        tx.commit()
        result
    } finally {
        tx.rollbackResult()
    }
}
