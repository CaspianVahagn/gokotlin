// P-546: a Go struct in a local `val` that is only read is a Go value; every use of the reference keeps the pointer.
import go.log.slog.Attr
import go.log.slog.int
import go.log.slog.string
import go.net.url.URL
import go.net.url.parse
import go.sync.Mutex
import go.sync.WaitGroup
import go.time.Time
import go.time.since
import go.time.unix
import gokotlin.concurrent.*

fun fixed(): Time = unix(1_000L, 0L).utc()
fun year(t: Time): Int = t.year()
fun orNull(t: Time?): String = if (t == null) "none" else t.year().toString()
fun <T> same(a: T, b: T): Boolean = a === b
fun <T> id(a: T): T = a

fun elapsed(): Boolean {
    val begin = fixed()
    return since(begin).seconds() > 0.0
}

fun fields(): String {
    val a = int("n", 1)
    return a.key + "=" + a.value.int64()
}

fun compared(): Boolean {
    val a = fixed()
    val b = fixed()
    return a.equal(b) && !a.before(b)
}

fun written(): String {
    val a = string("k", "v")
    a.key = "changed"
    val read = { a.key }
    a.key += "!"
    return read() + a.key
}

fun outlives(): () -> String {
    val a = string("k", "v")
    var n = 0
    return { n++; a.key += n; a.key }
}

fun inLoop(): String {
    val reads = mutableListOf<() -> String>()
    for (i in 0..2) {
        val a = int("n", i)
        a.key += i
        reads.add { a.key }
    }
    return reads.joinToString(",") { it() }
}

fun methodValue(): String {
    val a = int("n", 7)
    val f = { a.string() }
    a.key = "late"
    return f() + " " + a.string()
}

fun locked(): Int {
    val m = Mutex()
    val wg = WaitGroup()
    var n = 0
    repeat(4) {
        wg.add(1)
        go { m.lock(); n += 1; m.unlock(); wg.done() }
    }
    wg.wait()
    return n
}

fun change(a: Attr) { a.key = "other" }

// the uses of the reference
fun passed(): String { val a = string("k", "v"); change(a); return a.key }
fun aliased(): String { val a = string("k", "v"); val b = a; b.key = "b"; return a.key + same(a, b) }
fun inList(): String { val a = string("k", "v"); val l = listOf(a); l[0].key = "l"; return a.key }
fun generic(): String { val a = string("k", "v"); id(a).key = "g"; return a.key + same(a, a) }
fun asAny(): String { val a = string("k", "v"); val x: Any = a; return if (x is Attr) x.key + a.key else "no" }
fun nullable(): String { val a: Time? = if (year(fixed()) > 1) fixed() else null; return orNull(a) + orNull(fixed()) }
fun kept(): String { val a = string("k", "v"); val h = Holder(a); h.a.key = "h"; return a.key }
class Holder(val a: Attr)
fun returned(): Attr { val a = string("k", "v"); a.key = "r"; return a }
fun variable(): String { var a = string("k", "v"); val b = a; a = string("k2", "v"); b.key = "x"; return a.key }
fun shadowed(): String {
    val a = string("k", "v")
    val out = a.key
    if (out == "k") { val a = string("inner", "v"); change(a); return out + a.key }
    return out
}
fun pointer(): String { val u = parse("http://h/x"); u.host = "g"; return u.string() }

fun main() {
    println(elapsed()); println(fields()); println(compared()); println(written())
    val o = outlives(); o(); println(o())
    println(inLoop()); println(methodValue()); println(locked())
    println(passed()); println(aliased()); println(inList()); println(generic()); println(asAny())
    println(nullable()); println(kept()); println(returned().key); println(variable()); println(shadowed()); println(pointer())
}
