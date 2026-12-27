// P-764: a local map of mutable lists that nothing holds or changes any more, where a map of read-only lists is expected: `rt.MapOfLists`, not told from Kotlin's view
data class Point(val x: Int, val y: Int)
data class Path(val steps: List<Int>)
class Node(val id: Int)
open class Animal(val name: String) { override fun toString() = name }
class Dog(name: String) : Animal(name)
class Index(val byLength: Map<Int, List<String>>) { var later: Map<Int, List<String>> = emptyMap() }

fun <K, V> index(xs: List<V>, key: (V) -> K): Map<K, List<V>> {
    val m = mutableMapOf<K, MutableList<V>>()
    for (x in xs) m.getOrPut(key(x)) { mutableListOf() }.add(x)
    return m
}

fun byHand(xs: List<String>): Map<Int, List<String>> {
    val m = HashMap<Int, MutableList<String>>()
    for (x in xs) {
        val l = m[x.length]
        if (l == null) m[x.length] = mutableListOf(x) else l.add(x)
    }
    for ((_, l) in m) l.sort()
    m.values.forEach { it.reverse() }
    m.remove(9)
    return if (xs.isEmpty()) emptyMap() else m
}

fun applied(xs: List<String>): Map<Int, List<String>> =
    mutableMapOf<Int, MutableList<String>>().apply { for (x in xs) getOrPut(x.length) { mutableListOf() }.add(x) }

fun built(xs: List<String>): Map<Int, List<String>> = buildMap<Int, MutableList<String>> { for (x in xs) getOrPut(x.length) { mutableListOf() }.add(x) }

fun grouped(xs: List<String>): Map<Int, List<String>> = xs.groupByTo(mutableMapOf()) { it.length }

fun Iterable<String>.folded(): Map<Int, List<String>> =
    fold(mutableMapOf<Int, MutableList<String>>()) { m, x -> m.getOrPut(x.length) { mutableListOf() }.add(x); m }

fun first(xs: List<String>, n: Int): Map<Int, List<String>> {
    val m = mutableMapOf<Int, MutableList<String>>()
    try {
        for (x in xs) m.getOrPut(x.length) { mutableListOf() }.add(x)
        check(xs.size > n)
        return m
    } catch (e: IllegalStateException) {
        m[0] = mutableListOf("few")
        return m
    }
}

fun maybe(xs: List<String>): Map<Int, List<String>>? {
    var m: MutableMap<Int, MutableList<String>>? = null
    for (x in xs) {
        if (m == null) m = mutableMapOf()
        m.getOrPut(x.length) { mutableListOf() }.add(x)
    }
    return m
}

// the values of an inner map, a wider element type, a Collection and an Iterable
fun <A, B, V> nested(xs: List<V>, a: (V) -> A, b: (V) -> B): Map<A, Map<B, List<V>>> {
    val m = mutableMapOf<A, MutableMap<B, MutableList<V>>>()
    for (x in xs) m.getOrPut(a(x)) { mutableMapOf() }.getOrPut(b(x)) { mutableListOf() }.add(x)
    return m
}

fun animals(xs: List<Dog>): Map<Int, List<Animal>> {
    val m = mutableMapOf<Int, MutableList<Dog>>()
    for (x in xs) m.getOrPut(x.name.length) { mutableListOf() }.add(x)
    return m
}

fun collections(xs: List<String>): Map<Int, Collection<String>> {
    val m = mutableMapOf<Int, MutableList<String>>()
    for (x in xs) m.getOrPut(x.length) { mutableListOf() }.add(x)
    return m
}

fun iterables(xs: List<String>): Map<Int, Iterable<String>> {
    val m = mutableMapOf<Int, MutableList<String>>()
    for (x in xs) m.getOrPut(x.length) { mutableListOf() }.add(x)
    return m
}

// a set or a map in the map has one Go type for both: no copy
fun <K, V> sets(xs: List<V>, key: (V) -> K): Map<K, Set<V>> {
    val m = mutableMapOf<K, MutableSet<V>>()
    for (x in xs) m.getOrPut(key(x)) { mutableSetOf() }.add(x)
    return m
}

// keys that are stored by equals, as a key struct and by identity
fun paths(xs: List<Path>): Map<Path, List<Int>> {
    val m = mutableMapOf<Path, MutableList<Int>>()
    for (x in xs) m.getOrPut(x) { mutableListOf() }.add(x.steps.size)
    return m
}

fun points(xs: List<Point>): Map<Point, List<Int>> {
    val m = mutableMapOf<Point, MutableList<Int>>()
    for (x in xs) m.getOrPut(x) { mutableListOf() }.add(x.x)
    return m
}

class Graph<N> {
    private val edges = mutableListOf<Pair<N, N>>()
    fun edge(a: N, b: N) { edges.add(a to b) }
    fun adjacency(): Map<N, List<N>> {
        val m = mutableMapOf<N, MutableList<N>>()
        for ((a, b) in edges) {
            m.getOrPut(a) { mutableListOf() }.add(b)
            m.getOrPut(b) { mutableListOf() }
        }
        return m
    }
}

fun counted(xs: List<String>): Pair<Map<Int, List<String>>, Int> {
    val m = mutableMapOf<Int, MutableList<String>>()
    for (x in xs) m.getOrPut(x.length) { mutableListOf() }.add(x)
    return Pair(m, m.size)
}

fun show(m: Map<Int, List<String>>): String = m.keys.sorted().joinToString { "$it=${m[it]}" }
fun <K, V> sizes(m: Map<K, List<V>>): Int = m.values.sumOf { it.size }

fun main() {
    val xs = listOf("a", "bb", "c", "dd")
    println(show(index(xs) { it.length }))
    println(index(xs) { it[0] }['a'])
    println(show(byHand(xs)) + " " + byHand(emptyList()).size)
    println(show(applied(xs)))
    println(show(built(xs)))
    println(show(grouped(xs)))
    println(show(xs.folded()))
    println(show(first(xs, 1)) + " / " + show(first(xs, 9)))
    println(maybe(emptyList()))
    println(show(maybe(xs)!!))
    val n = nested(xs, { it.length }) { it[0] }
    println("${n[1]!!['a']} ${n[2]!!['d']} ${n.size}")
    println(animals(listOf(Dog("ada"), Dog("bob")))[3])
    println(collections(xs)[1])
    println(iterables(xs)[2]!!.toList())
    println(sets(xs) { it.length }[1]!!.size)
    // the order of the keys stays
    println(paths(listOf(Path(listOf(3, 1)), Path(listOf(2)), Path(listOf(3, 1)))))
    println(points(listOf(Point(1, 2), Point(1, 2), Point(3, 4)))[Point(1, 2)])
    val g = Graph<String>()
    g.edge("a", "b")
    g.edge("a", "c")
    println("${g.adjacency()["a"]} ${g.adjacency()["c"]}")
    val (counts, size) = counted(xs)
    println(show(counts) + " $size")

    // an argument, a property, a variable, an element: nothing changes the map afterwards
    val m = mutableMapOf(1 to mutableListOf("x"))
    m[1]!!.add("y")
    m[2] = mutableListOf()
    println(show(m) + " " + sizes(m))
    val holder = Index(m)
    holder.later = m
    val view: Map<Int, List<String>> = m
    println(show(holder.byLength) + " / " + show(holder.later) + " / " + show(view) + " " + (view == m) + " " + m.size)
    val all = mutableListOf<Map<Int, List<String>>>()
    for (i in 1..2) {
        val one = mutableMapOf<Int, MutableList<String>>()
        one.getOrPut(i) { mutableListOf() }.add("x$i")
        all.add(one)
    }
    println(all)
    val f: (Int) -> Map<Int, List<Int>> = { i ->
        val one = mutableMapOf<Int, MutableList<Int>>()
        one.getOrPut(i) { mutableListOf() }.add(i)
        one
    }
    println(f(3))
}
