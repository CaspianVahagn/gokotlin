// P-461: a function value is equal to itself only, by identity, wherever its elements are compared.
data class Box<T>(val value: T)

fun interface Listener {
    fun on(n: Int): Int
}

class Events {
    private val listeners = mutableListOf<(Int) -> Unit>()
    var seen = 0

    fun add(listener: (Int) -> Unit) {
        listeners.add(listener)
    }

    fun remove(listener: (Int) -> Unit): Boolean = listeners.remove(listener)

    fun emit(n: Int) {
        for (listener in listeners) listener(n)
    }

    fun on(n: Int) {
        seen += n
    }
}

fun adder(k: Int): (Int) -> Int = { n -> n + k }

fun top(n: Int): Int = n

fun <T> same(a: T, b: T): Boolean = a == b

// the reference made for the call is stored and searched: one value, so it is found (no diagnostic)
inline fun addAndFind(list: MutableList<(Int) -> Unit>, noinline listener: (Int) -> Unit): Int {
    list.add(listener)
    return list.indexOf(listener)
}

fun main() {
    val f = { n: Int -> n + 1 }
    val g = { n: Int -> n + 2 }
    val l = listOf(f, g)
    println(l == l)
    println(l == listOf(f, g))
    println(l != listOf(g, f))
    println(l.contains(f))
    println(g in l)
    println(l.indexOf(l[1]))
    println(l.lastIndexOf(f))
    println(l.hashCode() == listOf(f, g).hashCode())
    println(l - f == listOf(g))

    val m = mutableListOf(f, g)
    println(m.remove(f))
    println(m.size)
    println(m.remove(f))
    println(m[0](1))

    // two closures of one lambda with other captures
    val one = adder(1)
    val two = adder(2)
    println(listOf(one).contains(two))
    println(listOf(one).contains(adder(1)))
    println(listOf(one, two).indexOf(two))
    println(listOf(::top).contains(::top))

    println(Pair(f, 1) == Pair(f, 1))
    println(Pair(f, 1) == Pair(g, 1))
    println(Pair(f, 1).hashCode() == Pair(f, 1).hashCode())
    println(Box(f) == Box(f))
    println(Box(f) == Box(g))
    println(Box(f).hashCode() == Box(f).hashCode())
    println(mapOf("x" to f) == mapOf("x" to f))
    println(mapOf("x" to f) == mapOf("x" to g))
    println(same(f, f))
    println(same(f, g))

    val x: Any = f
    val y: Any = f
    println(x == y)
    println(x == g)
    println(x.equals(f))

    val none: ((Int) -> Int)? = null
    val some = listOf(none, f)
    println(some.indexOf(none))
    println(some.indexOf(null))
    println(some.contains(f))
    println(same(none, null))
    println(none == null)

    val array = arrayOf(f, g)
    println(array.contains(g))
    println(array.indexOf(f))

    val events = Events()
    val on: (Int) -> Unit = events::on
    val other: (Int) -> Unit = { n -> events.seen += 100 * n }
    events.add(on)
    events.add(other)
    events.emit(1)
    println(events.remove(on))
    println(events.remove(on))
    events.emit(1)
    println(events.seen)

    println(addAndFind(mutableListOf(), events::on))

    val listener = Listener { it * 2 }
    val checks = mutableListOf(listener)
    println(checks.contains(listener))
    println(checks.contains(Listener { it * 2 }))
    println(checks.remove(listener))
    println(checks.size)
}
