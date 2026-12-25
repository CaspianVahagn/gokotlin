interface Named
class A : Named { override fun toString() = "A" }
class B : Named { override fun toString() = "B" }
enum class Color { RED }

fun mixed(n: Int): Comparable<*>? {
    val a: Int? = null
    val b: String? = null
    return if (n == 1) a else b
}

fun <T> show(x: T) { print(x); println(x) }
fun <T : Comparable<T>> showComparable(x: T?) { print(x); println(x) }

fun main() {
    val a: Int? = null
    val b: String? = null
    val n = 1
    println(if (n == 1) a else b)
    print(if (n == 1) a else b)
    println()
    println(if (n == 2) a else b)
    println(if (n == 2) 1 else "s")
    println(if (n == 1) 1.0 else "s")
    println(if (n == 2) "s" else 'c')
    print(if (n == 1) 1 else "s")
    println()
    println(when (n) { 1 -> a; 2 -> b; else -> 'c' })
    println(when (n) { 2 -> a; 3 -> b; else -> 2.0 })
    val local = if (n == 1) a else b
    println(local)
    print(local)
    println()
    println("$local")
    println(a ?: b)
    println(mixed(1))
    print(mixed(2))
    println()
    val c: Comparable<*>? = null
    println(c)
    val d: Comparable<Int>? = a
    println(d)
    val e: Comparable<*> = 5.0
    println(e)
    val num: Number? = null
    println(num)
    println(if (n == 1) a else Color.RED)
    val named: Named? = if (n == 1) null else A()
    println(named)
    println(if (n == 1) named else B())
    val u: UInt? = null
    println(if (n == 1) u else b)
    val f: Boolean? = null
    println(if (n == 1) f else a)
    show<Comparable<*>?>(local)
    show<Int?>(a)
    show(if (n == 1) a else b)
    showComparable<Int>(a)
    val xs = listOf(local, 1, "x")
    println(xs)
    println(xs.first())
    stdlibNulls()
}

// the stdlib's interfaces and pointers: fmt prints a nil one as `<nil>`
fun stdlibNulls() {
    val iterator: Iterator<Int>? = null
    val sequence: Sequence<Int>? = null
    val result: Result<Int>? = null
    val comparator: Comparator<Int>? = null
    val closeable: AutoCloseable? = null
    println(iterator)
    print(sequence)
    println()
    println(result)
    println(comparator)
    println(closeable)
    println("$iterator $sequence $result $comparator $closeable")
}
