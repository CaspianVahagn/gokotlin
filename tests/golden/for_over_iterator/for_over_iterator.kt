// P-674: `for` over an iterator goes on where it was read, also the iterator of a range or a string as a value; `Iterator.asSequence()` is lazy and walks once
class Count(var n: Int) : Iterator<Int> {
    override fun hasNext() = n > 0
    override fun next() = n--
}

fun drain(it: Iterator<Int>) {
    for (x in it) println(x)
}

fun main() {
    val r = (1..4).iterator()
    println(r.next())
    for (x in r) println(x)
    for (x in r) println("never $x")
    drain((10 downTo 8).iterator())
    drain(Count(2))
    for (ch in "hé".iterator()) println(ch)
    val c = ('a'..'c').iterator()
    println(c.next())
    for (ch in c) println(ch)
    for (l in (1L..2L).iterator()) println(l)
    for (u in (1u..2u).iterator()) println(u)

    val xs = listOf(1, 2, 3, 4, 5, 6)
    val it = xs.iterator()
    println(it.next())
    val seq = it.asSequence()
    println(it.next())
    println(seq.take(2).toList())
    println(it.next())
    println(it.hasNext())
    try { println(seq.toList()) } catch (e: IllegalStateException) { println("once: ${e.message}") }

    val half = Count(5)
    for (x in half) { if (x == 3) break }
    println(half.asSequence().map { it * 10 }.toList())
    println((1..5).iterator().asSequence().filter { it % 2 == 1 }.sum())
    println("abc".iterator().asSequence().joinToString("-"))
    println(mapOf("k" to 1).iterator().asSequence().map { "${it.key}=${it.value}" }.first())
    for (x in setOf(7).iterator().asSequence()) println(x)
    val lazy = xs.iterator()
    lazy.asSequence().map { println("map $it"); it }
    println(lazy.next())
}
