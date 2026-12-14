// P-309: `ptr` of a parameter of a function that is not inline is the address of the function's own copy (S5-05): a pointer that leaves the function is a warning
val <T> T.dollar: Ptr<T>
    get() = ptr(this)

fun <T> addrOf(x: T): Ptr<T> = ptr(x)

fun keep(x: Long): Ptr<Long> {
    val p = ptr(x)
    return p
}

fun pick(x: Long, y: Long, first: Boolean): Ptr<Long> = if (first) ptr(x) else ptr(y)

class Holder(var p: Ptr<Long>)

fun store(h: Holder, x: Long) {
    h.p = ptr(x)
}

// no warning: the pointer stays in the function
fun bumped(x: Long): Long {
    val p = ptr(x)
    p.set(deref(p) + 1)
    return deref(p)
}

fun main() {
    var n = 1L
    addrOf(n).set(5)
    keep(n).set(6)
    n.dollar.set(7)
    pick(n, n, true).set(8)
    var start = 0L
    val h = Holder(ptr(start))
    store(h, n)
    h.p.set(9)
    var q = ptr(start)
    val capture = { x: Long -> q = ptr(x) }
    capture(n)
    println("$n ${deref(h.p)} ${deref(q)} $start ${bumped(n)}")
}
