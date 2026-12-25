import kotlin.collections.ArrayDeque

class Q<T> {
    private val items = ArrayDeque<T>()
    val size: Int get() = items.size
    fun push(x: T) { items.addLast(x) }
    fun pop(): T? = items.removeFirstOrNull()
    fun snapshot(): List<T> = items.toList()
}

fun <T> drain(d: ArrayDeque<T>): List<T> {
    val out = mutableListOf<T>()
    while (d.isNotEmpty()) out.add(d.removeFirst())
    return out
}

fun main() {
    val q = Q<String>()
    q.push("a")
    q.push("b")
    println(q.snapshot())
    println(q.pop())
    println(q.pop())
    println(q.pop())
    val d = ArrayDeque<Int>()
    d.add(1)
    d.add(2)
    d.addAll(d)
    println(d)
    println(drain(d))
    println(d)
    var total = 0
    val e = ArrayDeque(listOf(1, 2, 3))
    e.forEach { total += it }
    for (x in e) total += x
    println(total)
    val graph = mapOf(1 to listOf(2, 3), 2 to listOf(4), 3 to listOf(4), 4 to emptyList())
    val seen = mutableSetOf(1)
    val todo = ArrayDeque<Int>()
    todo.add(1)
    while (!todo.isEmpty()) {
        val n = todo.removeFirst()
        print("$n ")
        for (m in graph.getValue(n)) if (seen.add2(m)) todo.add(m)
    }
    println()
    println(e.toSet().size)
    println(e.joinToString("-"))
    println(e.first { it > 1 })
    println(e.count())
    println(e.size + e.last())
    println(e == e)
    addAllAndOperators()
}

fun <T> MutableSet<T>.add2(x: T): Boolean {
    val before = size
    add(x)
    return size > before
}

fun addAllAndOperators() {
    val d = ArrayDeque<Int>()
    println(d.addAll(listOf(1, 2))); println(d.addAll(emptyList<Int>())); println(d.addAll(setOf(3))); println(d.addAll(d)); println(d.addAll(arrayOf(4))); println(d.addAll(sequenceOf(5))); println(d)
    val val1 = d.add(6); println(val1)
    d += 7; d += listOf(8); d += arrayOf(9); d += sequenceOf(10); d += setOf(11); println(d)
    dequeValues()
    d -= listOf(1, 2); d -= setOf(3); d -= arrayOf(4); d -= sequenceOf(5); d -= 6; println(d); d -= d; println(d)
}

fun dequeValues() {
    val d = ArrayDeque(listOf(1, 2))
    println(d.set(0, 9)); d[1] = 8; println(d); val b = d.add(3); println(b)
}
