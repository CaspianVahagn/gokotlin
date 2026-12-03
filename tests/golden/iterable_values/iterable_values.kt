// Q124 (P-17): Iterable<T> is a Go interface (rt.Iterable): a class that implements it is a value of that type, a list passed as an Iterable is wrapped.
interface Shape {
    fun area(): Int
}

class Circle(val r: Int) : Shape {
    override fun area(): Int = r * 3
}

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

class WordIt(private val words: List<String>) : Iterator<String> {
    private var at = 0
    override fun hasNext(): Boolean = at < words.size
    override fun next(): String = words[at++]
}

private class Hidden : Iterable<String> {
    override fun iterator(): Iterator<String> = WordIt(listOf("a", "b"))
}

fun total(xs: Iterable<Int>): Int {
    var sum = 0
    for (x in xs) sum += x
    return sum
}

fun areas(xs: Iterable<Shape>): Int {
    var sum = 0
    for (x in xs) sum += x.area()
    return sum
}

fun firstOf(xs: Iterable<Int>): Int {
    val it = xs.iterator()
    return if (it.hasNext()) it.next() else -1
}

fun words(xs: Iterable<String>): String {
    var out = ""
    for (w in xs) out += w
    return out
}

fun main() {
    println(total(Countdown(4)))
    val items: Iterable<Int> = Countdown(3)
    println(total(items))
    println(firstOf(items))
    println(total(listOf(1, 2, 3)))
    val numbers = mutableListOf(5, 6)
    println(total(numbers))
    println(firstOf(emptyList()))
    println(areas(listOf(Circle(1), Circle(2))))
    val circles: List<Circle> = listOf(Circle(3))
    println(areas(circles))
    println(words(Hidden()))
    for ((i, x) in listOf("p", "q").withIndex()) println("$i$x")
    val more: Iterable<Int> = listOf(7, 8)
    for (x in more) println(x)
}
