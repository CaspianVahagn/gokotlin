// P-309: `ptr` of an inline function's parameter whose argument has no address that stays the same is an error at the call, never `&_t1` of a copy
import go.fmt.sscan

inline val <T> T.`$`: Ptr<T>
    get() = ptr(this)

inline fun <T> addr(x: T): Ptr<T> = ptr(x)

inline fun <T> addrAfter(x: T, f: () -> Unit): Ptr<T> {
    f()
    return ptr(x)
}

// reads the parameter as a value as well: with a field, an element or a `var` the pointer and the value would not be the same variable
inline fun <T> scanInto(x: T): T {
    sscan("1", ptr(x))
    return x
}

class Stats {
    var hits = 0L
    val twice: Long get() = hits * 2
}

fun next(): Long = 3

fun main() {
    sscan("1", addr(next()))
    sscan("2", 5L.`$`)
    val xs = mutableListOf(1L, 2L)
    var i = 0
    sscan("3", addr(xs[i++]))
    val m = mutableMapOf("k" to 1L)
    sscan("4", addr(m["k"]))
    val s = Stats()
    sscan("5", addr(s.twice))
    var k = 1
    sscan("6", addrAfter(xs[k]) { k = 0 })
    var st = Stats()
    sscan("7", addrAfter(st.hits) { st = Stats() })
    println(scanInto(xs[0]))
    var v = 0L
    println(scanInto(v))
    println("$i $k ${st.hits}")
}
