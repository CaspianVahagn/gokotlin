// P-211: three codegen edges found in P-207 / P-208. 1: a value whose Go type is `any` (`Comparable<*>`, the value type of a mixed literal; `Any?`) in a string
// template prints as an `Any` does (rt.ToString). 2: a `var` of type Iterable whose first value is a list is declared at its Kotlin type (rt.Iterable), so a
// later value of another Iterable can be assigned. 3: a `when` type switch whose subject Kotlin smart casts to a final class switches on it as an `any`.
interface Shape {
    fun area(): Int
}

class Sq(val side: Int) : Shape {
    override fun area(): Int = side * side
    override fun toString(): String = "Sq($side)"
}

class Circle(val r: Int) : Shape {
    override fun area(): Int = 3 * r * r
}

class ListIt<T>(private val items: List<T>) : Iterator<T> {
    private var at = 0
    override fun hasNext(): Boolean = at < items.size
    override fun next(): T = items[at++]
}

class Bag(private val items: List<Sq>) : Iterable<Sq> {
    override fun iterator(): Iterator<Sq> = ListIt(items)
    override fun toString(): String = "Bag$items"
}

class Countdown(private val from: Int) : Iterable<Int> {
    override fun iterator(): Iterator<Int> = ListIt((from downTo 1).toList())
}

fun total(shapes: Iterable<Shape>): Int {
    var sum = 0
    for (s in shapes) sum += s.area()
    return sum
}

fun kind(s: Shape): String {
    if (s is Sq) {
        return when (s) {
            is Circle -> "circle"
            else -> "square ${s.side}"
        }
    }
    return "other"
}

fun inner(s: Shape): String {
    if (s is Sq) {
        if (s is Circle && s.r > 0) return "circle"
        return "sq"
    }
    return "other"
}

fun nullable(s: Shape?): String {
    if (s !is Sq?) return "other"
    return when (s) {
        is Circle -> "circle"
        is Sq -> "sq ${s.side}"
        else -> "null"
    }
}

fun maybe(s: Sq?): String = when (s) {
    is Sq -> "sq ${s.side}"
    else -> "null"
}

fun boxed(x: Int?): String {
    return when (x) {
        is Int -> "int ${x + 1}"
        else -> "null"
    }
}

fun main() {
    // 1: templates
    val mixed = mapOf("n" to 1, "s" to "x", "d" to 1.5)
    val v: Comparable<*> = mixed["s"]!!
    println("$v")
    println("v=$v d=${mixed["d"]!!}")
    val n: Comparable<*>? = mixed["n"]
    println("n=$n")
    println("missing=${mixed["none"]}")
    val a: Any? = null
    println("a=$a")
    val b: Any? = Sq(5)
    println("b=$b")
    for (x in listOf(1, "a", 2.5)) println("<$x>")
    // 2: a var of type Iterable, its first value a list, then a class of the program, then another list
    var it: Iterable<Shape> = listOf(Sq(1), Circle(1))
    println(total(it))
    it = Bag(listOf(Sq(2)))
    println(total(it))
    it = listOf(Sq(3))
    println(total(it))
    var ints: Iterable<Int> = listOf(1)
    ints = Countdown(3)
    for (i in ints) println(i)
    var maybeIt: Iterable<Shape>? = listOf(Sq(1))
    println(maybeIt?.let { total(it) })
    maybeIt = null
    println(maybeIt == null)
    // 3: type switches on a subject smart cast to a final class
    println(kind(Sq(4)))
    println(kind(Circle(1)))
    println(inner(Sq(1)))
    println(maybe(null))
    println(maybe(Sq(6)))
    println(nullable(Sq(2)))
    println(nullable(Circle(2)))
    println(boxed(4))
    println(boxed(null))
}
