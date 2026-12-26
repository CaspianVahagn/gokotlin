// P-648: a list of `Unit` in classes, generic code, nullable lists, nested lists, `try`, `flatMap`, `buildList`.
data class H(val us: List<Unit>, val m: MutableList<Unit> = mutableListOf())
class G<T>(val xs: List<T>) { fun first(): T = xs[0]; fun last(): T? = if (xs.isEmpty()) null else xs[0] }
interface Src { fun all(): List<Unit>; val some: List<Unit>? }
class Im : Src { override fun all() = listOf(1).map { println("all") }; override val some: List<Unit>? = null }
fun <T> dup(xs: List<T>): List<T> = xs + xs
inline fun <T> each(xs: List<Int>, f: (Int) -> T): List<T> { val out = mutableListOf<T>(); for (x in xs) out.add(f(x)); return out }
fun opt(b: Boolean): List<Unit>? = if (b) listOf(Unit) else null
fun pr(vararg u: Any?) { for (x in u) println(x) }
fun last(n: Int): Unit = listOf(1).map { println("n$n") }.first()
fun main() {
    val h = H(listOf(1, 2).map { println(it) })
    println(h)
    println(h == H(listOf(Unit, Unit)))
    println(h.copy(us = emptyList()).us.size)
    println(h.hashCode() == H(listOf(Unit, Unit)).hashCode())
    println(G(h.us).first())
    println(Im().all())
    println(Im().some == null)
    println(dup(h.us).size)
    println(each(listOf(1, 2)) { println("e$it") })
    println(opt(true))
    println(opt(false)?.size)
    println(opt(true)!!.size)
    pr(h.us, h.us[0], Unit)
    val c = h.us
    println(c.zip(listOf(1, 2)))
    println(c.withIndex().map { (i, _) -> i })
    println(c.take(1) + c.drop(1))
    println(c.map { 1 })
    println(c.filter { true }.size)
    println(c.indexOf(Unit))
    println(c.mapIndexed { i, _ -> println("i$i") }.all { true })
    println(c.asSequence().toList())
    println(listOf(listOf(Unit), emptyList()).map { it.size })
    val arr = Array(2) { it }.map { println("a$it") }
    println(arr)
    println("ab".map { println(it) })
    println(mapOf(1 to 2).map { (k, v) -> println(k + v) })
    println(setOf(3).map { println(it) })
    println(listOf(1, 2).flatMap { x -> listOf(x).map { println("fm$it") } })
    println(listOf(3).fold(listOf<Unit>()) { acc, x -> println(x); acc + Unit })
    val lateU = ArrayList<Unit>()
    lateU.add(last(4))
    lateU[0] = println("set")
    println(lateU)
    val nested = listOf(1).map { a -> listOf(2).map { b -> println(a + b) } }
    println(nested)
    val r = try { listOf(1).map { check(it > 1) } } catch (e: IllegalStateException) { emptyList() }
    println(r)
    val any: Any = c
    println(any)
    val pick = if (c.size > 1) c else listOf(1).map { println(it) }
    println(pick.size)
    println(listOf(1).map { x -> if (x > 1) return println("gone") })
    println(buildList { add(println("bl")) })
    println(listOf(1).mapIndexedNotNull { i, x -> if (x > 0) i else null })
    println(runCatching { listOf(1).map { println(it) } }.getOrNull())
}
