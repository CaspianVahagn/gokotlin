// P-309: `ptr` of an inline function's parameter or receiver is the address of the caller's variable, field or element, not of a copy
import go.fmt.sscan

inline val <T> T.`$`: Ptr<T>
    get() = ptr(this)

inline fun <T> addr(x: T): Ptr<T> = ptr(x)

// passes its parameter on to another inline function
inline fun <T> addrOf(y: T): Ptr<T> = addr(y)

// a lambda of the inline function's own code that is bound to the receiver
inline fun <T> T.addrLet(): Ptr<T> = let { ptr(it) }

// two pointers to the one parameter
inline fun setBoth(x: Long, a: Long, b: Long) {
    ptr(x).set(a)
    ptr(x).set(deref(ptr(x)) + b)
}

// reads its parameter as a value too: with a `val` or a parameter as the argument, both are that variable
inline fun <T> scanInto(x: T, text: String): T {
    sscan(text, ptr(x))
    return x
}

class Stats { var hits = 0L; var name = "" }

class Grid(val cells: MutableList<Long>) {
    var total = 0L
    fun bumpTotal() { sscan("5", addr(total)) }
}

fun scanFirst(p: Long) {
    var q = p
    sscan("3", addr(q))
    println("$q ${scanInto(p, "4")} $p")
}

fun main() {
    val xs = mutableListOf(1L, 2L)
    sscan("42", addr(xs[1]))
    sscan("43", xs[0].`$`)
    val s = Stats()
    sscan("7", s.hits.`$`)
    sscan("gopher", addr(s.name))
    var n = 0L
    sscan("1", addr(n))
    sscan("8", n.`$`)
    val i = 1
    sscan("9", addrOf(xs[i]))
    val arr = arrayOf("a", "b")
    sscan("z", addr(arr[0]))
    setBoth(s.hits, 10, 5)
    var m = 0L
    setBoth(m, 2, 3)
    val g = Grid(mutableListOf(0L, 0L))
    g.bumpTotal()
    sscan("6", addr(g.cells[1]))
    with(s) { sscan("11", addr(hits)) }
    sscan("12", s.name.addrLet())
    var j = 0
    while (j < 2) {
        sscan("${j + 20}", g.cells[j].`$`)
        j++
    }
    println("${xs[0]} ${xs[1]} ${s.hits} ${s.name} $n ${arr[0]} $m ${g.total} ${g.cells}")
    scanFirst(0)
}
