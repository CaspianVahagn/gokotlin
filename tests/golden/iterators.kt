class CountIt(private var left: Int) : Iterator<Int> {
    override fun hasNext(): Boolean = left > 0
    override fun next(): Int {
        val v = left
        left--
        return v
    }
}

class Countdown(private val from: Int) : Iterable<Int> {
    override fun iterator(): Iterator<Int> = CountIt(from)
}

fun total(xs: Countdown): Int {
    var sum = 0
    for (x in xs) sum += x
    return sum
}

fun main() {
    for (x in CountIt(2)) println(x)
    for (x in Countdown(3)) println(x)
    println(total(Countdown(4)))
    val it: Iterator<Int> = CountIt(1)
    println(it.hasNext())
    println(it.next())
    println(it.hasNext())
}
