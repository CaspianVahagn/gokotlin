// P-648: a list of `Unit`, of which `xs.map { println(it) }` makes one, is a `[]struct{}`.
var log = ""
fun note(s: String) { log += s }
fun check2(a: Int): Unit { if (a > 2) throw IllegalStateException("big $a") }
class Box<T>(val v: T) { fun get(): T = v }
fun units(n: Int): List<Unit> = List(n) { note("u") }
fun take(xs: List<Unit>) = xs.size
fun <T> sizeOf(xs: List<T>) = xs.size
fun main() {
    val a = listOf(1, 2).map { println(it) }
    println(a)
    println(a.size)
    listOf(1, 2).map { println(it) }
    println(listOf(1, 2, 3).zipWithNext { x, y -> note("$x$y") }.size)
    println(log)
    val u: List<Unit> = listOf(Unit, Unit)
    println(u == listOf(Unit, Unit))
    println(u.first())
    println(take(u) + take(units(3)) + sizeOf(u))
    val m = mutableListOf<Unit>()
    m.add(Unit)
    m += Unit
    m.add(println("in"))
    println(m)
    println(Unit in m)
    for (x in m) println("$x ${m[0]}")
    for (x in m) println(x)
    val any: Any = m[0]
    println(any)
    println(a + m)
    println(m.map { "<$it>" })
    println(m.joinToString())
    println(m.reversed().last())
    m.forEach { println(it) }
    val (d1, d2) = m
    println("$d1$d2")
    println(m.isEmpty())
    m.removeAt(0)
    println(m.size)
    println(runCatching { check2(1) }.isSuccess)
    println(runCatching { check2(1) }.getOrThrow())
    println(listOf(1, 2).mapIndexed { i, x -> note("$i$x") })
    println((1..2).map { note("r") })
    println(Box(Unit).get())
    println(Pair(Unit, 1))
    println(listOf(1).map(::note2))
    println(listOf(listOf(Unit)).flatten())
    println(log)
    println(listOf(1).map { })
    println(listOf(1).map { x -> x.let { note("$it") } })
    println(listOf(1).map { run { note("z") } })
    val f: (Int) -> Unit = { note("f$it") }
    println(listOf(1).map(f))
    println(listOf(1).map { return@map })
    println(log)
}
fun note2(n: Int) { note("$n") }
