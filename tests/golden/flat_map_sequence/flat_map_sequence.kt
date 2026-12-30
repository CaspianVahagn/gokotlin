// P-835: `flatMap`, `flatMapIndexed` and `flatMapTo` whose lambda gives a `Sequence` (of a list, a set, an array, a map), and the other way round a `Sequence` with a collection
interface Shape { val size: Int }
data class Square(override val size: Int) : Shape
data class Circle(override val size: Int) : Shape

class Node(val value: Int, val children: List<Node>) {
    fun values(): Sequence<Int> = sequenceOf(value) + children.flatMap { it.values() }
}

fun <T, R> expand(xs: List<T>, f: (T) -> Sequence<R>): List<R> = xs.flatMap(f)

fun twice(n: Int): Sequence<Int> = sequenceOf(n, n)

fun firstOver(xs: List<Int>, limit: Int): Int {
    xs.flatMap { if (it > limit) return it; sequenceOf(it) }
    return -1
}

fun traced(n: Int): Int {
    println("element $n")
    return n
}

fun lists(xs: List<Int>) {
    println(listOf(1, 2).flatMap { sequenceOf(it) })
    println(xs.flatMap { x -> xs.asSequence().filter { it != x }.map { it * x } })
    println(xs.flatMap { if (it > 1) sequenceOf(it, null) else emptySequence() })
    println(xs.flatMap { x -> if (x == 2) return@flatMap emptySequence<Int>(); sequenceOf(x) })
    val shapes: List<Shape> = xs.flatMap { sequenceOf(Square(it)) }
    println(shapes)
    println(xs.flatMap { sequenceOf(Square(it), Circle(it)) }.map { it.size })
    println(xs.flatMap(::twice))
    println(expand(xs) { sequenceOf("a$it", "b$it") })
    println(firstOver(xs, 1))
    println(xs.flatMap { x -> sequenceOf(1, 2).map { traced(x * 10 + it) } })
    println(xs.flatMapIndexed { i, x -> sequenceOf(i, x) })
    println(Node(1, listOf(Node(2, listOf(Node(3, emptyList()))), Node(4, emptyList()))).values().toList())
    // the lambda gives a list, a set or an Iterable as before
    println(xs.flatMap { listOf(it, it) } + xs.flatMap { setOf(it) } + xs.flatMapIndexed { i, x -> List(i) { x } })
}

fun others(xs: List<Int>) {
    println(setOf(7).flatMap { sequenceOf(it, it) })
    println(arrayOf("a", "b").flatMap { sequenceOf(it, it) })
    println(arrayOf("a", "b").flatMapIndexed { i, s -> sequenceOf(s + i) })
    val m = mapOf("k" to listOf(1, 2))
    println(m.flatMap { (k, v) -> v.asSequence().map { k + it } })
    println(m.flatMap { e -> setOf(e.key) } + m.flatMap { it.value })
    val out = mutableListOf<Any>("start")
    xs.flatMapTo(out) { sequenceOf(it) }
    m.flatMapTo(out) { it.value.asSequence() }
    m.flatMapTo(out) { setOf(it.key) }
    "ab".flatMapTo(out) { setOf(it, it) }
    println(out)
    val set = mutableSetOf<Int>()
    xs.flatMapTo(set) { sequenceOf(it, 1) }
    xs.flatMapTo(set) { listOf(it * 5) }
    arrayOf(8).flatMapTo(set) { setOf(it) }
    println(set.sorted())
    println(xs.flatMapTo(LinkedHashSet<Square>()) { sequenceOf(Square(it), Square(3)) }.toList())
}

fun sequences(xs: List<Int>) {
    val lazy = xs.asSequence().flatMapIndexed { i, x -> sequenceOf(i, x).map { traced(it) } }
    println("nothing has run")
    println(lazy.first())
    println(lazy.take(3).toList())
    println(xs.asSequence().flatMapIndexed { i, x -> List(i) { x } }.toList())
    println(xs.asSequence().flatMapIndexed { i, x -> setOf(i + x) }.toList())
    println(sequenceOf(1, 2).flatMapTo(mutableListOf()) { listOf(it, it) })
    println(sequenceOf(1, 2).flatMapTo(mutableListOf()) { sequenceOf(it, -it) })
}

fun main() {
    val xs = listOf(1, 2, 3)
    lists(xs)
    others(xs)
    sequences(xs)
}
