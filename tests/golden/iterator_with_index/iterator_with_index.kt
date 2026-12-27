// P-675: `withIndex()` of an iterator counts what it has not handed out yet, and reads it as the result is read.
class Count(var n: Int) : Iterator<Int> {
    override fun hasNext() = n > 0
    override fun next() = n--
}

fun main() {
    val xs = listOf("a", "b", "c", "d")
    val it = xs.iterator()
    it.next()
    for ((i, s) in it.withIndex()) println("$i $s")
    println(it.hasNext())
    for (e in Count(3).withIndex()) println(e)
    val w = (5..7).iterator().withIndex()
    println(w.next().value)
    for ((i, x) in w) println(i + x)
    val half = xs.iterator().withIndex()
    for ((i, s) in half) { if (i == 1) break }
    println(half.next())
    println(Count(2).withIndex().asSequence().map { it.index * it.value }.toList())
}
