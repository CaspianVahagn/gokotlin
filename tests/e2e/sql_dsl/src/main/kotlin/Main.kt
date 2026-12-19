@file:GoBlankImport("modernc.org/sqlite")

import go.context.background
import go.context.withCancel
import go.database.sql.*
import go.time.Time
import gokotlin.GoBlankImport
import gokotlin.sql.*
import go.example.com.rodriver.open as openReadOnlyHonoured

// P-279: gokotlin.sql reads on modernc.org/sqlite: queryAll, queryFirst, queryFirstOrNull, forEachRow, the ctx forms, Tx, isNoRows, NULL into Long?.
class Item(val id: Long, val name: String, val qty: Long?)

fun items(db: DB): List<Item> =
    db.queryAll("SELECT id, name, qty FROM item ORDER BY id") {
        var id = 0L
        var name = ""
        var qty: Long? = null
        scan(ptr(id), ptr(name), ptr(qty))
        Item(id, name, qty)
    }

fun named(db: DB, name: String): Item? =
    db.queryFirstOrNull("SELECT id, name, qty FROM item WHERE name = ?", name) {
        var id = 0L
        var n = ""
        var qty: Long? = null
        scan(ptr(id), ptr(n), ptr(qty))
        Item(id, n, qty)
    }

fun nameOf(db: DB, id: Long): String =
    db.queryFirst("SELECT name FROM item WHERE id = ?", id) {
        var n = ""
        scan(ptr(n))
        n
    }

fun show(i: Item?) = if (i == null) "none" else "${i.id}:${i.name}:${i.qty}"

fun dump(db: DB, label: String) {
    println("$label: " + db.queryAll("SELECT name FROM item ORDER BY id") {
        var n = ""
        scan(ptr(n))
        n
    })
}

// the transaction ends the function: a defer tx.Rollback()
fun addTwo(db: DB, a: String, b: String) = db.transaction {
    exec("INSERT INTO item (name) VALUES (?)", a)
    exec("INSERT INTO item (name) VALUES (?)", b)
}

// the transaction does not end the function
fun addThenCount(db: DB, a: String): Long {
    db.transaction {
        exec("INSERT INTO item (name) VALUES (?)", a)
    }
    return db.queryFirst("SELECT count(*) FROM item") {
        var c = 0L
        scan(ptr(c))
        c
    }
}

// a non-local return out of the block (the lambda of the inline transaction returns from earlyReturn) rolls back
fun earlyReturn(db: DB, name: String): String {
    db.transaction {
        exec("INSERT INTO item (name) VALUES (?)", name)
        if (name.startsWith("e")) return "returned"
    }
    return "finished"
}

// P-407: several reads in one read-only transaction (one snapshot)
fun countAndFirst(db: DB): String = db.readTransaction {
    val n = queryValue<Long>("SELECT count(*) FROM item")
    val first = queryValue<String>("SELECT name FROM item ORDER BY id LIMIT 1")
    "$n $first"
}

fun main() {
    val db = open("sqlite", ":memory:")
    db.setMaxOpenConns(1)
    db.exec("CREATE TABLE item (id INTEGER PRIMARY KEY, name TEXT NOT NULL, qty INTEGER)")
    db.exec("INSERT INTO item (id, name, qty) VALUES (?, ?, ?)", 1, "apple", 5)
    db.exec("INSERT INTO item (id, name, qty) VALUES (?, ?, ?)", 2, "pear", null)
    db.exec("INSERT INTO item (id, name, qty) VALUES (?, ?, ?)", 3, "plum", 0)

    println(items(db).joinToString { show(it) })
    println(show(named(db, "pear")))
    println(show(named(db, "kiwi")))
    println(nameOf(db, 3))

    // no row: queryFirst throws the Go sql.ErrNoRows
    try {
        nameOf(db, 99)
    } catch (e: GoError) {
        println("no rows: ${e.isNoRows}")
    }
    // a failing query is a GoError that is not ErrNoRows, and the rows are closed
    try {
        db.queryAll("SELECT nope FROM item") { 0 }
    } catch (e: GoError) {
        println("bad query: ${e.isNoRows}")
    }

    // P-290: queryValue / queryValueOrNull
    val total = db.queryValue<Long>("SELECT count(*) FROM item")
    val first = db.queryValue<String>("SELECT name FROM item WHERE id = ?", 1)
    println("value: $total $first")
    println("or null: ${db.queryValueOrNull<Long>("SELECT id FROM item WHERE name = ?", "kiwi")} ${db.queryValueOrNull<Long>("SELECT id FROM item WHERE name = ?", "plum")}")
    println("nullable: ${db.queryValue<Long?>("SELECT qty FROM item WHERE id = 2")} ${db.queryValue<Long?>("SELECT qty FROM item WHERE id = 1")}")
    try {
        db.queryValue<Long>("SELECT qty FROM item WHERE id = 2")
    } catch (e: GoError) {
        println("null into Long: ${e.isNoRows}")
    }
    try {
        db.queryValue<Long>("SELECT id FROM item WHERE id = 99")
    } catch (e: GoError) {
        println("value no rows: ${e.isNoRows}")
    }
    // P-400: a Go struct T (Time) is scanned through a pointer: a NULL is the same scan error as for a number
    db.exec("CREATE TABLE ev (id INTEGER PRIMARY KEY, at DATETIME)")
    db.exec("INSERT INTO ev (id, at) VALUES (1, '2024-05-06 07:08:09')")
    db.exec("INSERT INTO ev (id, at) VALUES (2, NULL)")
    println("time: ${db.queryValue<Time>("SELECT at FROM ev WHERE id = 1").year()}")
    println("time or null: ${db.queryValueOrNull<Time>("SELECT at FROM ev WHERE id = 1")?.year()} ${db.queryValueOrNull<Time>("SELECT at FROM ev WHERE id = 99") == null}")
    println("time nullable: ${db.queryValue<Time?>("SELECT at FROM ev WHERE id = 2") == null} ${db.queryValue<Time?>("SELECT at FROM ev WHERE id = 1")?.year()}")
    try {
        db.queryValue<Time>("SELECT at FROM ev WHERE id = 2")
    } catch (e: GoError) {
        println("null into Time: ${e.isNoRows}")
    }
    try {
        db.queryValueOrNull<Time>("SELECT at FROM ev WHERE id = 2")
    } catch (e: GoError) {
        println("null into Time or null: ${e.isNoRows}")
    }
    db.transaction {
        val inTx = queryValue<Long>("SELECT count(*) FROM item")
        val none = queryValueOrNull<String>("SELECT name FROM item WHERE id = 99")
        println("tx value: $inTx $none")
    }
    println("ctx value: ${db.queryValue<String>(background(), "SELECT name FROM item WHERE id = ?", 3)}")

    // streaming and an early non-local exit
    var sum = 0L
    db.forEachRow("SELECT id FROM item WHERE id > ?", 1) {
        var id = 0L
        scan(ptr(id))
        sum += id
    }
    println("sum $sum")

    // ctx forms
    val ctx = background()
    var count = 0
    db.forEachRow(ctx, "SELECT id FROM item") { count++ }
    println("count $count")
    println(db.queryAll(ctx, "SELECT name FROM item WHERE qty IS NULL") {
        var n = ""
        scan(ptr(n))
        n
    })

    // Tx: reads see the writes of the transaction; the connection is the single one of the pool
    val tx = db.begin()
    tx.exec("UPDATE item SET qty = 7 WHERE name = ?", "pear")
    println(show(tx.queryFirstOrNull("SELECT id, name, qty FROM item WHERE name = ?", "pear") {
        var id = 0L
        var n = ""
        var qty: Long? = null
        scan(ptr(id), ptr(n), ptr(qty))
        Item(id, n, qty)
    }))
    println(tx.queryAll(ctx, "SELECT name FROM item ORDER BY id DESC") {
        var n = ""
        scan(ptr(n))
        n
    })
    tx.rollback()
    println(show(named(db, "pear")))

    // Conn (ctx forms only)
    val conn = db.conn(ctx)
    println(conn.queryFirst(ctx, "SELECT count(*) FROM item") {
        var c = 0L
        scan(ptr(c))
        c
    })
    conn.close()

    // transaction { }: commit
    addTwo(db, "t1", "t2")
    dump(db, "commit")
    println("count ${addThenCount(db, "t3")}")
    dump(db, "commit mid")

    // rollback on an exception thrown inside the block (tail form)
    try {
        db.transaction {
            exec("INSERT INTO item (name) VALUES (?)", "lost1")
            throw IllegalStateException("boom")
        }
    } catch (e: IllegalStateException) {
        println("caught ${e.message}")
    }
    dump(db, "after exception")

    // rollback on a failing statement (the error is a GoError)
    try {
        db.transaction {
            exec("INSERT INTO item (name) VALUES (?)", "lost2")
            exec("INSERT INTO nope (name) VALUES (?)", "x")
        }
    } catch (e: GoError) {
        println("failed statement")
    }
    dump(db, "after failed statement")

    // rollback on a non-local return out of the block
    val r1 = earlyReturn(db, "early")
    println(r1)
    dump(db, "after return")
    val r2 = earlyReturn(db, "normal")
    println(r2)
    dump(db, "after normal")

    // ctx form with TxOptions on DB (a cancelled ctx fails at BeginTx, nothing is written; the options are passed on)
    val opts = TxOptions()
    opts.isolation = LevelSerializable
    val (cancelled, cancel) = withCancel(ctx)
    cancel()
    try {
        db.transaction(cancelled, opts) {
            execContext(cancelled, "INSERT INTO item (name) VALUES (?)", "iso-lost")
        }
    } catch (e: GoError) {
        println("cancelled ctx")
    }
    dump(db, "cancelled")
    db.transaction(ctx, TxOptions()) {
        execContext(ctx, "INSERT INTO item (name) VALUES (?)", "ctx1")
    }
    dump(db, "ctx commit")
    try {
        db.transaction(ctx) {
            execContext(ctx, "INSERT INTO item (name) VALUES (?)", "ctx-lost")
            throw IllegalStateException("ctx boom")
        }
    } catch (e: IllegalStateException) {
        println("caught ${e.message}")
    }
    dump(db, "ctx rollback")

    // ctx form on Conn (with options)
    val conn2 = db.conn(ctx)
    conn2.transaction(ctx, null) {
        execContext(ctx, "INSERT INTO item (name) VALUES (?)", "conn1")
    }
    try {
        conn2.transaction(ctx) {
            execContext(ctx, "INSERT INTO item (name) VALUES (?)", "conn-lost")
            throw IllegalStateException("conn boom")
        }
    } catch (e: IllegalStateException) {
        println("caught ${e.message}")
    }
    conn2.close()
    dump(db, "conn")

    // P-407: readTransaction reads, also in the ctx form and on a Conn
    println("read: ${countAndFirst(db)}")
    println("read ctx: " + db.readTransaction(ctx) {
        val noQty = queryValue<Long>(ctx, "SELECT count(*) FROM item WHERE qty IS NULL")
        val all = queryValue<Long>(ctx, "SELECT count(*) FROM item")
        "$noQty/$all"
    })
    val conn3 = db.conn(ctx)
    println("read conn: " + conn3.readTransaction(ctx) {
        val names = queryAll(ctx, "SELECT name FROM item WHERE id <= ? ORDER BY id", 2) {
            var n = ""
            scan(ptr(n))
            n
        }
        names + queryValue<String>(ctx, "SELECT name FROM item WHERE id = 3")
    })
    conn3.close()
    // modernc.org/sqlite ignores TxOptions.ReadOnly: a write inside a readTransaction is committed like in any transaction
    db.readTransaction {
        exec("INSERT INTO item (name) VALUES (?)", "ro-written")
        println("write inside readTransaction on modernc: no error")
    }
    dump(db, "modernc ignores ReadOnly")
    // rollback on an exception, as transaction { }
    try {
        db.readTransaction {
            exec("INSERT INTO item (name) VALUES (?)", "ro-lost")
            throw IllegalStateException("read boom")
        }
    } catch (e: IllegalStateException) {
        println("caught ${e.message}")
    }
    dump(db, "read rollback")

    // a driver that honours ReadOnly (rodriver: modernc with PRAGMA query_only during a read-only transaction, as PostgreSQL / MySQL do it):
    // reads work, a write inside is the driver's error and the transaction is rolled back; a normal transaction writes afterwards
    val ro = openReadOnlyHonoured("sqlite", ":memory:")
    ro.setMaxOpenConns(1)
    ro.exec("CREATE TABLE item (id INTEGER PRIMARY KEY, name TEXT NOT NULL)")
    ro.exec("INSERT INTO item (name) VALUES (?)", "a")
    try {
        ro.readTransaction {
            println("honoured read: ${queryValue<Long>("SELECT count(*) FROM item")}")
            exec("INSERT INTO item (name) VALUES (?)", "b")
            println("not reached")
        }
    } catch (e: GoError) {
        println("honoured write: ${e.message}")
    }
    ro.transaction {
        exec("INSERT INTO item (name) VALUES (?)", "c")
        exec("INSERT INTO item (name) VALUES (?)", "d")
    }
    println("honoured after: " + ro.queryAll("SELECT name FROM item ORDER BY id") {
        var n = ""
        scan(ptr(n))
        n
    })
    ro.close()
}
