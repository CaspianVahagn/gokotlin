// P-347 (ADR-0055): the uses of a value class with several properties beyond its declaration (golden `value_class_multi_field`): a `var` property of a class
// that holds the value (a write is a field write), `Comparable` with `sorted()` / `maxOrNull()`, `contains` / `indexOf` with Kotlin's equals (a NaN field),
// a companion object, a key inside a data class key struct and a `Pair` key, `when` over values and types, `vararg`, a generic class and function, an
// interface delegated to a property (`by inner`), struct tags (`@GoTags`) as on a final class; a value class of one Double property compares with
// Kotlin's equals too (NaN, -0.0)
import gokotlin.GoTags
import gokotlin.GoTagNaming

@GoTags("json", naming = GoTagNaming.SnakeCase)
value class Pos(val lineNo: Int, val col: Int)

value class Segment(val start: Int, val stop: Int) : Comparable<Segment> {
    override fun compareTo(other: Segment): Int = start - other.start
    companion object {
        val EMPTY = Segment(0, 0)
        fun of(n: Int) = Segment(n, n + 1)
    }
}
value class Point(val x: Double, val y: Double)
value class Line(val a: Point, val b: Point)
value class Celsius(val degrees: Double)
enum class Kind { A, B }
value class Name(val s: String)
value class Tagged(val kind: Kind, val name: Name)
class Text(var value: Segment, var maybe: Segment?)
class Gen<T>(val v: T)
data class K(val s: Segment, val n: Int)
data class TaggedKey(val t: Tagged)

interface Sized {
    fun size(): Int
}

class Fixed(val n: Int) : Sized {
    override fun size(): Int = n
}

value class Sizer(val inner: Sized, val tag: Int) : Sized by inner

fun all(vararg xs: Segment): Int = xs.size

fun <T> same(a: T, b: T): Boolean = a == b

fun describe(x: Any): String = when (x) {
    is Segment -> "seg " + x.start
    is Point -> "point " + x.x
    else -> "other"
}

fun pick(p: Point): String = when (p) {
    Point(1.0, 2.0) -> "one-two"
    else -> "else"
}

fun main() {
    val t = Text(Segment(1, 2), null)
    t.value = Segment(t.value.start, 5)
    t.maybe = t.value
    println(t.value)
    println(t.maybe)
    val g = Gen(Segment(3, 4))
    println(g.v.stop)
    val xs = listOf(Segment(5, 6), Segment(1, 2), Segment(3, 4))
    println(xs.sorted())
    println(xs.sortedBy { it.stop }.first())
    println(xs.contains(Segment(1, 2)))
    println(xs.indexOf(Segment(3, 4)))
    println(xs.firstOrNull { it.start > 10 })
    println(xs.maxOrNull())
    val zero = 0.0
    val nan = zero / zero
    val ps = listOf(Point(nan, 1.0), Point(-0.0, 0.0))
    println(ps.contains(Point(nan, 1.0)))
    println(ps.contains(Point(0.0, 0.0)))
    println(Line(Point(nan, 1.0), Point(1.0, 1.0)) == Line(Point(nan, 1.0), Point(1.0, 1.0)))
    println(Tagged(Kind.A, Name("x")) == Tagged(Kind.A, Name("x")))
    println(mapOf(Tagged(Kind.B, Name("y")) to 1)[Tagged(Kind.B, Name("y"))])
    println(all(Segment(1, 1), Segment(2, 2)))
    println(same(Point(nan, 0.0), Point(nan, 0.0)))
    println(same(Segment(1, 1), Segment(1, 1)))
    println(describe(Segment(7, 8)))
    println(describe(Point(1.0, 2.0)))
    println(pick(Point(1.0, 2.0)))
    println(Segment.EMPTY)
    println(Segment.of(3))
    println(mapOf(K(Segment(1, 2), 3) to "k")[K(Segment(1, 2), 3)])
    println(mapOf(Pair(Segment(1, 2), 3) to "p")[Pair(Segment(1, 2), 3)])
    val miss: Segment? = null
    println("$miss")
    val pa: Point? = Point(nan, 1.0)
    val pb: Point? = Point(nan, 1.0)
    println(pa == pb)
    val lst: List<Segment?> = listOf(null, Segment(1, 1))
    println(lst)
    val m = mutableMapOf<String, Segment>()
    m["a"] = Segment(9, 9)
    println(m.getOrPut("b") { Segment(8, 8) })
    println(m)
    println(Sizer(Fixed(3), 1).size())
    println(Sizer(Fixed(3), 1) == Sizer(Fixed(3), 1))
    println(Celsius(nan) == Celsius(nan))
    println(Celsius(0.0) == Celsius(-0.0))
    println(Celsius(0.0) != Celsius(-0.0))
    println(setOf(Celsius(nan), Celsius(nan)).size)
    println(mapOf(TaggedKey(Tagged(Kind.A, Name("x"))) to "tk")[TaggedKey(Tagged(Kind.A, Name("x")))])
    println(Pos(3, 4))
}
