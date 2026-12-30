// P-856: `compareTo`, `<`, `>` ... of a value whose type is `Comparable<T>` itself, or an interface or abstract class that only inherits it
class Version(val n: Int) : Comparable<Version> {
    override fun compareTo(other: Version) = n - other.n
    override fun toString() = "v$n"
}

@JvmInline
value class Id(val n: Int) : Comparable<Id> {
    override fun compareTo(other: Id) = other.n - n
}

enum class Color { RED, GREEN, BLUE }

interface Shape : Comparable<Shape> {
    val area: Int
}

class Square(val side: Int) : Shape {
    override val area get() = side * side
    override fun compareTo(other: Shape) = area - other.area
    override fun toString() = "Square($side)"
}

abstract class Key<T> : Comparable<T>

class Name(val s: String) : Key<String>() {
    override fun compareTo(other: String) = s.compareTo(other)
}

class Limit<T>(val max: Comparable<T>, var value: T) {
    val reached: Boolean get() = max <= value
}

data class Row(val c: Comparable<Int>, val v: Comparable<Version>?)

fun <T> order(c: Comparable<T>, t: T) = c.compareTo(t)
fun <T : Any> orderOrNull(c: Comparable<T>?, t: T) = c?.compareTo(t)
fun <T> below(c: Comparable<T>, xs: List<T>) = xs.filter { c > it }
inline fun <T> less(c: Comparable<T>, t: T) = c < t

fun left(): Comparable<String> {
    print("left ")
    return "m"
}

fun right(): String {
    print("right ")
    return "z"
}

fun main() {
    val c: Comparable<Int> = 5
    println("${c.compareTo(3)} ${c.compareTo(9)} ${c < 3} ${c > 3} ${c <= 5} ${c >= 6}")
    val s: Comparable<String> = "abc"
    println("${s < "abd"} ${s > "ab"} ${s.compareTo("abc")}")
    val v: Comparable<Version> = Version(3)
    println("${v.compareTo(Version(1))} ${v < Version(4)}")
    val e: Comparable<Color> = Color.GREEN
    println("${e > Color.RED} ${e < Color.RED} ${e.compareTo(Color.GREEN)} ${order(Color.RED, Color.BLUE)} ${s.compareTo("a")} ${order('a', 'd')}")
    val id: Comparable<Id> = Id(1)
    println("${id < Id(2)} ${id.compareTo(Id(5))}")
    val d: Comparable<Double> = 2.5
    val l: Comparable<Long> = 7L
    val ch: Comparable<Char> = 'c'
    val b: Comparable<Boolean> = true
    println("${d < 2.6} ${d < Double.NaN} ${l > 6L} ${ch < 'd'} ${b > false}")

    println("${order(5, 3)} ${order("a", "b")} ${order(Version(1), Version(5))} ${order(Id(1), Id(5))} ${order(Color.RED, Color.BLUE) < 0} ${order(3L, 4L)}")
    println("${orderOrNull(null, 4)} ${orderOrNull(3, 4)} ${below(3, listOf(1, 2, 3))} ${below(Version(2), listOf(Version(1), Version(2)))} ${less(1, 2)} ${less(c, 1)}")
    println("${Limit(5, 7).reached} ${Limit("b", "a").reached} ${Limit(Version(1), Version(0)).reached}")
    println(left() < right())

    val a: Shape = Square(3)
    val shapes = listOf(a, Square(1), Square(2))
    println("${a > Square(2)} ${a.compareTo(shapes[1])} ${shapes.sorted()} ${shapes.max()} ${maxOf(a, shapes[1])} ${a.coerceAtMost(shapes[2])}")
    val key: Key<String> = Name("b")
    println("${key > "a"} ${key < "a"}")

    val rows = listOf(Row(3, Version(1)), Row(1, Version(5)), Row(2, null))
    println(rows.sortedWith(compareBy { it.c }).map { it.c })
    println(rows.sortedWith(compareBy { it.v }).map { it.v })
    println("${compareValues(c, rows[0].c)} ${compareValues(rows[0].v, rows[1].v) < 0} ${rows[0].v?.compareTo(Version(9))}")

    val f = c::compareTo
    println("${f(3)} ${listOf(3, 9).map(c::compareTo)}")
}
