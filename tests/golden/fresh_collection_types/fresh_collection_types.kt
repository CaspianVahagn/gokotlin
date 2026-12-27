// P-777: the list or map that an inlined function fills has the type of the place that takes it: no copy, and no diagnostic for a map
interface Shape { fun area(): Int }
data class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
class Holder(xs: List<Int>) { val shapes: List<Shape> = xs.map { Sq(it) }; var last: List<Shape?> = emptyList() }

fun total(xs: List<Shape>): Int = xs.sumOf { it.area() }
fun result(n: List<Int>): List<Shape> = n.map { Sq(it) }
fun <T : Shape> bound(n: List<Int>, f: (Int) -> T): List<Shape> { val r: List<Shape> = n.map { f(it) }; return r }

inline fun <T, R> List<T>.each(f: (T) -> R): List<R> {
    val out = ArrayList<R>()
    for (x in this) { if (out.size > 5) break; out.add(f(x)) }
    return out
}
// not only written: the list is read, or a closure has it
inline fun <T, R> List<T>.checked(f: (T) -> R): List<R> { val out = ArrayList<R>(); for (x in this) { out.add(f(x)); println(out.last()) }; return out }
inline fun <T, R> List<T>.watched(sizes: MutableList<() -> Int>, f: (T) -> R): List<R> { val out = ArrayList<R>(); sizes.add { out.size }; for (x in this) out.add(f(x)); return out }

fun lists(n: List<Int>) {
    val a: List<Shape> = n.map { Sq(it) }
    val c: Map<Int, Shape> = n.associateWith { Sq(it) }
    println("${a.sumOf { it.area() }} ${c.size}")
    println("${total(n.map { Sq(it) })} ${total(result(n))} ${total(bound(n) { Sq(it + 1) })}")
    val boxes: List<Int?> = n.filter { it > 1 }.map { it * 2 }
    println(boxes)
    val some: List<Shape> = n.mapNotNull { if (it > 1) Sq(it) else null }
    val flat: List<Any> = n.flatMap { listOf(it, it * 10) }
    println("$some $flat")
    val nested: List<List<Shape>> = n.map { i -> (0 until i).map { Sq(it) } }
    println(nested)
    val ints: List<Any?> = listOf<Any>(1, "a", 2).filterIsInstance<Int>()
    println(ints)
    val h = Holder(n)
    h.last = n.mapIndexed { i, v -> Sq(i * v) }
    println("${h.shapes} ${h.last}")
}

fun maps(n: List<Int>) {
    val named: Map<String, Shape?> = n.associate { "k$it" to Sq(it) }
    val by: Map<Int, Shape> = n.map { Sq(it) }.associateBy { it.s }
    println("${named["k2"]?.area()} ${by.getValue(3).area()}")
    val more: Map<Int, Shape> = by.mapValues { Sq(it.key + 1) }
    println(more.getValue(3).area())
}

fun tuples(n: List<Int>) {
    val p: Pair<List<Shape>, List<Shape>> = n.map { Sq(it) }.partition { it.s > 1 }
    println("${p.first} ${p.second}")
    val q: Pair<String, List<Any>> = "a" to n.map { it + 1 }
    println(q)
}

fun early(n: List<Int>): List<Shape> {
    val r: List<Shape> = n.map { if (it == 9) return emptyList() else Sq(it) }
    return r
}

// the variable keeps its value when the lambda throws
fun thrown(n: List<Int>): List<Shape> {
    var r: List<Shape> = emptyList()
    try { r = n.map { if (it > 2) throw IllegalStateException("no") else Sq(it) } } catch (e: IllegalStateException) { println(e.message) }
    return r
}

fun own(n: List<Int>) {
    val a: List<Shape> = n.each { Sq(it) }
    val b: List<Shape> = n.checked { Sq(it) }
    val sizes = ArrayList<() -> Int>()
    val c: List<Shape> = n.watched(sizes) { Sq(it) }
    println("$a $b $c ${sizes[0]()}")
}

fun main() {
    val n = listOf(1, 2, 3)
    lists(n)
    maps(n)
    tuples(n)
    println("${early(n)} ${early(listOf(1, 9))} ${thrown(n)}")
    own(n)
    // the types agree already
    val same = n.map { Sq(it) }
    val wide = n.map<Int, Shape> { Sq(it) }
    println("$same $wide")
}
