// P-808: `xs.withIndex().forEach { (i, x) -> }` is the loop of `for ((i, x) in xs.withIndex())`: no list of the pairs, no pair for an element
class Bag(val items: List<String>) : Iterable<String> {
    override fun iterator(): Iterator<String> = items.iterator()
}

class Holder(val items: MutableList<Int>) {
    fun scale() { items.withIndex().forEach { (i, x) -> items[i] = x * 10 } }
}

fun find(xs: List<String>, w: String): Int {
    xs.withIndex().forEach { (i, x) -> if (x == w) return i }
    return -1
}

fun cell(rows: List<List<Int>>, w: Int): Pair<Int, Int>? {
    rows.withIndex().forEach { (r, row) -> row.withIndex().forEach { (c, v) -> if (v == w) return r to c } }
    return null
}

fun source(): List<String> { println("source"); return listOf("s", "t") }

fun <T> each(xs: Iterable<T>, f: (Int, T) -> Unit) = xs.withIndex().forEach { (i, x) -> f(i, x) }

inline fun <T> inlined(xs: List<T>, f: (IndexedValue<T>) -> Unit) = xs.withIndex().forEach(f)

val top = listOf(1).also { l -> l.withIndex().forEach { (i, x) -> println("top $i $x") } }

fun main() {
    val xs = listOf("a", "b", "c")
    for ((i, x) in xs.withIndex()) println("$i $x")
    xs.withIndex().forEach { (i, x) -> println("$i $x") }
    xs.withIndex().forEach { println("${it.index} ${it.value}") }
    xs.withIndex().forEach { (val value, val index) -> println("$value $index") }
    xs.withIndex().forEach { (_, x) -> println(x) }
    xs.withIndex().forEach { (i) -> println(i) }
    xs.withIndex().forEach { println(it) }
    for (e in xs.withIndex()) println(e.value + e.index)
    // other sources
    arrayOf("a", null).withIndex().forEach { (i, x) -> println("array $i $x") }
    intArrayOf(4, 5).withIndex().forEach { (i, x) -> println("ints $i $x") }
    "xy".withIndex().forEach { (i, c) -> println("string $i $c") }
    setOf(7).withIndex().forEach { (i, x) -> println("set $i $x") }
    (3..4).withIndex().forEach { (i, x) -> println("range $i $x") }
    mapOf("k" to 1).entries.withIndex().forEach { (i, e) -> println("entry $i ${e.key}") }
    Bag(listOf("p", "q")).withIndex().forEach { (i, x) -> println("bag $i $x") }
    each(listOf(1, null)) { i, x -> println("each $i $x") }
    // the way out of the loop
    xs.withIndex().forEach { (i, x) -> if (i == 1) return@forEach; println("local $x") }
    println("${find(xs, "b")} ${find(xs, "z")} ${cell(listOf(listOf(1), listOf(2, 3)), 3)}")
    // a captured index
    val fs = mutableListOf<() -> String>()
    xs.withIndex().forEach { (i, x) -> fs += { "$i$x" } }
    setOf(8).withIndex().forEach { fs += { "${it.index}${it.value}" } }
    println(fs.map { it() })
    // the receiver runs once, before the loop
    source().withIndex().forEach { (i, x) -> println("$i $x") }
    xs.filter { it != "b" }.withIndex().forEach { (i, x) -> println("filter $i $x") }
    xs.filter { it != "b" }.map { it + it }.withIndex().forEach { (i, x) -> println("chain $i $x") }
    xs.map { println("map $it"); it.uppercase() }.withIndex().forEach { (i, x) -> println("$i $x") }
    (if (fs.isEmpty()) xs else listOf("one")).withIndex().forEach { (i, x) -> println("$i $x") }
    var v = xs
    v.withIndex().forEach { (i, x) -> v = listOf("$i$x") }
    println(v)
    val h = Holder(mutableListOf(1, 2))
    h.scale()
    println(h.items)
    h.items.withIndex().forEach { (i, x) -> if (i == 0) h.items[1] = 5; println("live $x") }
    inlined(xs) { (i, x) -> println("inlined $i $x") }
    // a name of the lambda that the source has too
    val i = setOf(9)
    i.withIndex().forEach { (i, x) -> println("shadow $i $x") }
    val x = 2
    (1..x).withIndex().forEach { (i, x) -> println("shadow $i $x") }
    println("$i $x")
}
