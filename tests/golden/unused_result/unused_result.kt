// P-830: a local that nothing reads in the Go that is made: the result of an inlined loop, a variable of a branch that a constant decides. It is `_ = x`, a temporary is none.
class Us(val n: Int) {
    init { println("Us $n") }
}

fun t(n: Int): Int {
    println("t $n")
    return n
}

fun results(xs: List<Int>, m: Map<Int, Int>) {
    val folded = xs.fold(0) { _, b -> b }
    val traced = xs.fold(t(0)) { a, b -> t(a + b) }
    val reduced = xs.reduce { a, b -> a + b }
    val firstValue = m.values.first()
    val firstKey = m.keys.first()
    val firstEntry = m.entries.first()
    val notNull = xs.firstNotNullOfOrNull { it }
    val any = xs.any { it > 1 }
    val index = xs.indexOfFirst { it > 1 }
    val some = xs.getOrElse(7) { t(9) }
    var later = xs.fold(0) { _, b -> b }
    later = t(4)
    println("results")
}

fun temporaries(xs: List<Int>) {
    xs.firstOrNull().let { println("first") }
    xs.lastOrNull { it > 1 }.let { println("last") }
    xs.fold(1) { _, b -> t(b) }.let { println("fold") }
    listOf<Int>().maxOrNull().let { println("max") }
}

fun branches() {
    val k = 5
    var a = 1
    if (run { a = 2; true }) println(a) else println(k)
    for (i in 1..2) if (run { a = i; true }) println(a) else println(-i)
    for (s in listOf("x")) if (run { a = 3; true }) println(a) else println(s)
    for ((i, s) in listOf("x").withIndex()) if (run { a = 4; true }) println(a) else println("$i$s")
    val f = { i: Int -> i + 1 }
    if (run { a = 5; true }) println(a) else println(f(2))
}

fun assigned() {
    var x = 0
    val set = { x = 5 }
    set()
    val y: Int
    if (t(1) == 1) y = t(2) else y = t(3)
}

/** The value of the key that comes twice is made, and is in no map. */
fun twice(): Int {
    var n = 1
    val size = mapOf(true to Us(n), true to Us(run { n = 2; n })).size
    return size + n
}

val top = run {
    val x = listOf(1).fold(0) { _, b -> b }
    6
}

class Holder(xs: List<Int>) {
    val n: Int

    init {
        val sum = xs.fold(0) { a, b -> a + b }
        n = t(8)
    }

    fun inObject(): Runnable = object : Runnable {
        override fun run() {
            val u = listOf(1).fold(0) { _, b -> b }
            println("run $n")
        }
    }
}

interface Runnable {
    fun run()
}

fun main() {
    results(listOf(1, 2, 3), mapOf(1 to 2))
    temporaries(listOf(2, 3))
    branches()
    assigned()
    println(twice())
    println(top)
    Holder(listOf(1)).inObject().run()
}
