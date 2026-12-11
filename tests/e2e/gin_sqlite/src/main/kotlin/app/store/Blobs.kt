package app.store

import go.database.sql.*

const val CREATE_BLOBS = "CREATE TABLE IF NOT EXISTS blobs (id INTEGER PRIMARY KEY AUTOINCREMENT, data BLOB NOT NULL)"

/**
 * P-235 (GK-073): a ByteArray given to `exec(sql, vararg args: Any?)` is the Go `[]byte` that database/sql stores as a BLOB, and `ptr(ct)` given to `scan` is the
 * `*[]byte` of the Kotlin variable, which `Scan` assigns. Returns the bytes read back and the SQLite type of the stored value.
 */
fun blobRoundTrip(db: DB, data: ByteArray): Pair<ByteArray, String> {
    db.exec(CREATE_BLOBS)
    val id = db.exec("INSERT INTO blobs (data) VALUES (?)", data).lastInsertId()
    var ct = ByteArray(0)
    var kind = ""
    db.queryRow("SELECT data, typeof(data) FROM blobs WHERE id = ?", id)!!.scan(ptr(ct), ptr(kind))
    return Pair(ct, kind)
}

/** A BLOB scanned into an `Any?` is a Go `[]byte` there: `is ByteArray` holds and the cast reads it as the ByteArray. -1 when it is no ByteArray. */
fun blobAsAny(db: DB, data: ByteArray): Int {
    db.exec(CREATE_BLOBS)
    val id = db.exec("INSERT INTO blobs (data) VALUES (?)", data).lastInsertId()
    var v: Any? = null
    db.queryRow("SELECT data FROM blobs WHERE id = ?", id)!!.scan(ptr(v))
    return if (v is ByteArray) (v as ByteArray).size else -1
}
