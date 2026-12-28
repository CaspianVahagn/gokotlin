// P-784: a local or a top-level property that is another name of an existing array has the Go type of that array: `val a: Array<out Shape> = cs` is `a := cs`, and what is read from it is a `*Sq`
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }

val squares: Array<Sq> = arrayOf(Sq(1), Sq(2))
val shapes: Array<out Shape> = squares
private val maybe: Array<out Shape?> = arrayOf<Sq?>(Sq(1), null)

var current: Array<out Shape> = squares

fun isNull(x: Any?): Boolean = x == null
fun area(x: Shape?): Int = if (x == null) -1 else x.area()
fun <T> size(xs: Array<out T>): Int = xs.size
fun <T> first(xs: Array<out T>): T = xs[0]
inline fun total(xs: Array<out Shape>): Int { var n = 0; for (x in xs) n += x.area(); return n }

fun main() {
    val sq = arrayOf(Sq(3), null)
    val a: Array<out Shape?> = sq
    println(a.size)
    println(a.map { isNull(it) })
    for (x in a) println(area(x))
    for ((i, x) in a.withIndex()) println("$i ${isNull(x)}")
    val x: Shape? = a[1]
    println(isNull(x))
    println(isNull(a[1]))
    a.forEach { println(area(it)) }
    // a write through the other name is seen, as the array is not copied
    sq[1] = Sq(5)
    println(area(a[1]))
    println(a === sq)
    println(size(a))
    println(area(first(a)))
    val it = a.iterator()
    while (it.hasNext()) println(area(it.next()))
    println(a.asSequence().map { area(it) }.toList())
    val list: List<Shape?> = a.toList()
    println(list.map { area(it) })
    println(a.filterNotNull().sumOf { it.area() })

    squares[0] = Sq(7)
    println(shapes.sumOf { it.area() })
    println(total(squares) + total(shapes))
    println(maybe.map { isNull(it) })

    val ints = arrayOf(1, 2)
    val any: Array<out Any?> = ints
    for (n in any) println(isNull(n))
    println(any.joinToString { "<$it>" })
    var b: Array<out Shape> = squares
    println(b[1].area())
    b = arrayOf(Sq(9))
    println(b[0].s)
    val none: Array<out Shape>? = if (ints.size > 5) squares else null
    println(none?.size)
    println(none == null)
    current = arrayOf(Sq(4))
    println(current[0].area())
    current = squares
    println(current === squares)
    // every variable of a swap is a name of the same arrays
    var left: Array<out Shape> = squares
    var right: Array<out Shape> = arrayOf(Sq(6))
    val t = left
    left = right
    right = t
    println("${left[0].area()} ${right.size}")
}
