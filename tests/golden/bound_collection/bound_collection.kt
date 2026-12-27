// P-775: a type parameter whose bound is a collection: the value is the collection where one is expected, and stays a `T` where it is handed on
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }

fun <T : List<Int>> c(x: T) = x.size
fun <T, C : Collection<T>> C.second(): Int = this.size

fun <T : List<Int>> reads(x: T): String {
    var n = 0
    for (i in x.indices) n += x[i]
    for (e in x) n += e
    val (a, b) = x
    val copy: List<Int> = x
    return "$n $a$b ${x.last()} ${x.sum()} ${x.map { it + 1 }} ${2 in x} ${copy.size} ${plain(x)} ${x == listOf(1, 2)} $x"
}
fun plain(xs: Iterable<Int>) = xs.count()

// the caller keeps its own list: the result is the T that came in
fun <T : MutableList<Int>> T.with(e: Int): T {
    add(e)
    this[0] = this[0] + 10
    return also { println(it.size) }
}
fun <T : List<Int>> T.logged(): T {
    println(size)
    return this
}

fun <E, C : Collection<E>> all(x: C): List<E> {
    val out = ArrayList<E>()
    for (e in x) out.add(e)
    return out + x.first() + x.asSequence().toList()
}
fun <T : Set<Int>> set(x: T) = "${x.size} ${1 in x} ${x.toList().sorted()}"
fun <T : MutableSet<Int>> grow(x: T): T { x += 3; return x }
fun <K, V, M : Map<K, V>> keys(x: M): Int {
    var n = 0
    for ((_, _) in x) n++
    return n + x.size
}
fun <T : MutableMap<String, Int>> put(x: T): T { x["z"] = x.getOrPut("y") { 4 } + 1; return x }
fun <T : List<Shape>> areas(x: T) = x.sumOf { it.area() }
fun <T : List<Int>?> orNone(x: T): Int = x?.size ?: -1
fun <T : List<Int>> optional(x: T?): Int = if (x == null) -1 else x.size
fun <T> both(x: T): Int where T : Collection<Int>, T : List<Int> = x[0] + x.size
fun <S : List<Int>, T : S> through(x: T): Int = c(x) + x.size

fun <T : ArrayDeque<Int>> queue(x: T): T { x.addLast(3); println(x.first() + x.size + x.sum()); return x }

class Box<C : List<Int>>(val items: C) {
    fun total() = items.sum()
    fun <D : MutableList<Int>> into(to: D): D { to.addAll(items); return to }
}

fun main() {
    println(c(listOf(1, 2)))
    println(listOf(1).second())
    println(reads(listOf(1, 2)))
    println(reads(mutableListOf(1, 2)))
    val mine = mutableListOf(1)
    println("${mine.with(5)} $mine")
    mine.logged().add(6)
    println(mine)
    println(all(listOf("a", "b")))
    println(set(setOf(1, 2)))
    println(grow(mutableSetOf(1)).size)
    println(keys(mapOf("a" to 1)))
    println(put(mutableMapOf("a" to 1)).toList().sortedBy { it.first })
    println(areas(listOf(Sq(1), Sq(2))))
    println("${orNone(null)} ${orNone(listOf(1))} ${optional<List<Int>>(null)} ${optional(listOf(1))}")
    println(both(listOf(3)))
    println(through(mutableListOf(1, 2)))
    println(queue(ArrayDeque(listOf(1, 2))).last())
    val box = Box(listOf(1, 2))
    println("${box.total()} ${box.into(mine)} $mine")
}
