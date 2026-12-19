// P-399 (ADR-0055 amendment): `ptr(v)` of a Go struct variable is `&v`, a `**T`. Kotlin holds the struct by its pointer `*T` (ADR-0009), and `ptr` is the
// address of the variable, whatever its type: `Ptr<Time>` is `**time.Time`. A Go destination that fills a struct takes the struct itself, which is the
// `*T` it writes into (a struct with a pointer-receiver method, such as `time.Time`, stays the pointer in an `any`, P-270): `scan(at)` is `Scan(at)`.
import go.database.sql.Rows
import go.encoding.json.unmarshal
import go.errors.`as` as errorsAs
import go.io.fs.PathError
import go.os.open
import go.time.Time
import go.time.unix

class Row(var at: Time)

value class Span(val start: Int, val stop: Int)

fun stamp(p: Ptr<Time>) {
    p.set(unix(7, 0).utc())
}

fun widen(p: Ptr<Span>) {
    p.set(Span(deref(p).start, deref(p).stop + 1))
}

// a row read (not run: no driver in a golden). `ptr(at)` would be `&at`, a `**time.Time`, which database/sql fills by reflection with a new struct
// (two more allocations per column and row, and a NULL sets `at` to nil); the struct itself is `Scan(at)`, written in place (a NULL is an error)
fun readRow(rows: Rows): Pair<Long, Row> {
    var id = 0L
    val at = Time()
    rows.scan(ptr(id), at)
    return id to Row(at)
}

fun isNull(t: Time?): Boolean = t == null

fun errOf(path: String): GoError? = try {
    open(path)
    null
} catch (e: GoError) {
    e
}

fun main() {
    // into `any` (a destination): `&at`, the address of the variable; JSON follows it into the struct the variable points to
    var at = Time()
    unmarshal("\"2026-12-19T10:00:00Z\"".encodeToByteArray(), ptr(at))
    println(at.unix())
    // JSON `null` sets the variable to nil (Go's rule for a pointer target, Q708)
    var gone = Time()
    unmarshal("null".encodeToByteArray(), ptr(gone))
    println(isNull(gone))

    // the struct itself: Kotlin passes the pointer `*time.Time`, which JSON writes into; `null` leaves it as it is
    val at2 = Time()
    unmarshal("\"2026-12-19T11:00:00Z\"".encodeToByteArray(), at2)
    println(at2.unix())
    unmarshal("null".encodeToByteArray(), at2)
    println(at2.unix())

    // a typed `Ptr<Time>` parameter is a `**time.Time`: the write replaces the variable's struct
    var at3 = Time()
    val shared = at3
    stamp(ptr(at3))
    println(at3.unix().toString() + " " + shared.isZero())

    // reassigned after `ptr`: the pointer is the variable's, so it sees the new struct
    val p3 = ptr(at3)
    at3 = unix(9, 0)
    println(deref(p3).unix())

    // a `val` and a field of a class: the same address of a variable
    val fixed = Time()
    stamp(ptr(fixed))
    println(fixed.unix())
    val row = Row(Time())
    stamp(ptr(row.at))
    println(row.at.unix())

    // errors.As needs the address of the variable (`**fs.PathError`, the type of the error); the struct itself would make it panic
    var pe = PathError()
    println(errorsAs(errOf("/nonexistent/p399"), ptr(pe)).toString() + " " + pe.op)

    // a value class with several properties is a Go struct value (ADR-0055): `ptr(s)` is `&s`, a `*Span`
    var s = Span(1, 2)
    widen(ptr(s))
    println(s.stop)
}
