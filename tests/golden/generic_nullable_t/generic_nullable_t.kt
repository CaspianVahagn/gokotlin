// Q112 (P-17): inside a generic declaration a `T?` is rt.Opt[T], so `Cache<Int>` can hold a `T?` although `int` has no nil.
class Point(val x: Int, val y: Int) {
    override fun toString(): String = "($x, $y)"
}

class Cache<T> {
    var last: T? = null

    fun store(x: T): T? {
        val old = last
        last = x
        return old
    }

    fun has(): Boolean = last != null

    fun lastOr(d: T): T = last ?: d

    fun clear() {
        last = null
    }
}

class Opt<T>(val v: T?) {
    fun orElse(d: T): T = if (v != null) v else d

    fun describe(): String = "opt " + v

    fun force(): T = v!!
}

fun <T> firstOr(xs: List<T>, d: T?): T? = if (xs.isEmpty()) d else xs[0]

fun <T> show(x: T?): String = if (x == null) "none" else "some " + x

fun <T> same(a: T?, b: T?): Boolean = a == b

fun <T> label(x: T?): String = x?.toString() ?: "-"

fun <T> ifPresent(x: T?, f: (T) -> Unit) {
    if (x != null) f(x)
}

fun <T> pick(a: T?, b: T?): T? = a ?: b

fun main() {
    val c = Cache<Int>()
    println(c.has())
    println(c.last)
    println(c.store(1))
    println(c.store(2))
    println(c.last)
    println(c.lastOr(9))
    c.last = 5
    println(c.last)
    c.clear()
    println(c.has())
    println(c.lastOr(9))

    val s = Cache<String?>()
    println(s.last)
    s.last = "a"
    println(s.store(null))
    println(s.last)

    val p = Opt(Point(1, 2))
    println(p.v)
    println(p.orElse(Point(0, 0)))
    println(p.describe())
    println(p.force())
    val n = Opt<Point>(null)
    println(n.v)
    println(n.orElse(Point(0, 0)))
    println(n.describe())
    val i = Opt(7)
    println(i.v)
    println(i.describe())

    println(firstOr(listOf(3, 4), 0))
    println(firstOr(emptyList<Int>(), null))
    println(firstOr(emptyList<Point>(), Point(8, 8)))
    println(firstOr(listOf("x"), "y"))
    println(show(5))
    println(show<Int>(null))
    println(show(Point(1, 1)))
    println(same(1, 1))
    println(same(1, null))
    println(same<Int>(null, null))
    println(label(12))
    println(label<Int>(null))
    println(label(Point(2, 3)))
    ifPresent(4) { println("got " + it) }
    ifPresent<Int>(null) { println("never") }
    println(pick(null, 6))
    println(pick(1, 2))
    println(pick<Point>(null, null))
}
