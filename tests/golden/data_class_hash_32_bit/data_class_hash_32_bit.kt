// P-806: the generated `hashCode` of a data class or value class is the 32-bit number of the JVM, also over a `hashCode` of the program, which has the 64 bits of `Int`.
data class D(val a: Double, val b: Double)
data class Mix(val i: Int, val l: Long, val s: String, val c: Char, val b: Boolean, val f: Float, val by: Byte, val sh: Short)
data class Uns(val a: UInt, val b: ULong, val c: UByte, val d: UShort)
data class Nul(val i: Int?, val s: String?, val d: D?, val x: Double?, val any: Any?)
data class Box<T>(val v: T, val n: Int)
data class Tree<T>(val v: T, val l: Tree<T>?, val r: Tree<T>?)
data class Lists(val xs: List<D>, val m: Map<String, D>, val s: Set<D>, val a: Pair<D, D>, val t: Triple<D, D, D>, val arr: DoubleArray)

// one property: its hash as it is where it has 32 bits
data class OneDouble(val a: Double)
data class OneList(val xs: List<D>)
data class OneD(val d: D)
data class OneDNull(val d: D?)
data class One<T>(val v: T)

class Own(val x: Int, val y: Int) {
    override fun hashCode(): Int = 31 * x + y
    override fun equals(other: Any?): Boolean = other is Own && x == other.x && y == other.y
}
data class OneOwn(val o: Own)
data class OneOwnNull(val o: Own?)
data class OneAny(val o: Any?)
data class TwoOwn(val o: Own, val p: Own)

interface Shape
data class Sq(val side: Double, val name: String) : Shape
class Odd(val n: Int) : Shape {
    override fun hashCode() = n * 1000003
    override fun equals(other: Any?) = other is Odd && other.n == n
}
data class OneShape(val s: Shape)
data class TwoShapes(val s: Shape, val t: Shape?)

value class Meters(val v: Double)
value class OwnId(val o: Own)
value class DId(val d: D)
data class Ids(val m: Meters, val n: Meters?, val o: OwnId)

data object Idle
sealed interface Event {
    data object Stop : Event
    data class Move(val x: Double, val y: Double) : Event
}

open class Base(val k: Double, val m: Double) {
    override fun hashCode(): Int = D(k, m).hashCode()
    override fun equals(other: Any?) = other is Base && other.k == k && other.m == m
}
class Sub(k: Double) : Base(k, 2.0) {
    override fun hashCode(): Int = super.hashCode()
}
data class OneBase(val b: Base)

fun <T> generic(x: T): Int = x.hashCode()
inline fun <reified T> inlined(x: T): Int = x.hashCode()
fun erased(x: Any?): Int = x.hashCode()
fun p(name: String, vararg hashes: Any?) = println("$name ${hashes.joinToString(" ")}")

fun main() {
    val d = D(1.0, 2.0)
    p("equal on every path", d.hashCode(), generic(d), inlined(d), erased(d), (1.0 to 2.0).hashCode(), OneD(d).hashCode(), OneDNull(d).hashCode(), One(d).hashCode(), DId(d).hashCode(), Event.Move(1.0, 2.0).hashCode())
    p("primitives", Mix(-7, 1L shl 40, "hello world", 'x', true, -1.5f, -3, 300).hashCode(), Mix(2147483647, Long.MIN_VALUE, "zzzzzzzzzz", '\uffff', false, Float.NaN, 127, -1).hashCode())
    p("unsigned", Uns(4000000000u, 18000000000000000000u, 200u, 60000u).hashCode())
    p("nullable", Nul(null, null, null, null, null).hashCode(), Nul(-5, "abc", d, -0.0, d).hashCode(), OneDNull(null).hashCode(), One<String?>(null).hashCode())
    p("generic class", Box(d, 5).hashCode(), Box<D?>(null, 5).hashCode(), Box(Box(Box("some text", -9), 2), 1).hashCode(), Tree(-1, Tree(123456789, null, null), Tree(3, null, Tree(4, null, null))).hashCode())
    val lists = Lists(listOf(d, D(3.0, -4.0)), mapOf("k" to d, "q" to D(0.1, 0.2)), setOf(d, D(9.9, 8.8)), d to d, Triple(d, d, d), doubleArrayOf(1.5, 2.5))
    p("collections", lists.hashCode(), lists.xs.hashCode(), OneList(lists.xs).hashCode(), lists.m.hashCode(), lists.s.hashCode(), lists.a.hashCode(), lists.t.hashCode())
    for (e in mapOf(1 to d)) p("entry", e.hashCode())
    p("one", OneDouble(1.5).hashCode())

    val o = Own(2000000000, 7) // 62000000007 in 64 bits
    p("own", OneOwn(o).hashCode(), OneOwnNull(o).hashCode(), OneOwnNull(null).hashCode(), OneAny(o).hashCode(), One(o).hashCode(), OwnId(o).hashCode(), erased(OwnId(o)), TwoOwn(o, Own(5, 6)).hashCode())
    p("own in a collection", (o to o).hashCode(), listOf(o).hashCode(), setOf(o).hashCode(), mapOf(o to 1).hashCode(), Result.success(o).hashCode())
    for (e in mapOf(1 to o)) p("own in an entry", e.hashCode())
    p("interface", OneShape(Odd(999999)).hashCode(), OneShape(Sq(2.5, "sq")).hashCode(), TwoShapes(Odd(-77777), Sq(1.0, "a")).hashCode(), TwoShapes(Odd(77777), null).hashCode())
    p("value class", Meters(12.75).hashCode(), Ids(Meters(1.0), null, OwnId(o)).hashCode(), Ids(Meters(1.0), Meters(2.0), OwnId(o)).hashCode())
    p("object", Idle.hashCode(), Event.Stop.hashCode(), Idle, Event.Stop)
    p("super", Base(1.0, 2.0).hashCode(), Sub(1.0).hashCode(), OneBase(Sub(1.0)).hashCode())

    val m = HashMap<D, Int>()
    for (i in 0 until 50) m[D(i * 1.0, i / 3.0)] = i
    p("keys", (0 until 50).sumOf { m[D(it * 1.0, it / 3.0)] ?: -1 }, D(3.0, 1.0) in m, D(1.0, 3.0) in m)
    val any = linkedSetOf<Any>(d, DId(d), OneOwn(o), OwnId(o), 1.0 to 2.0)
    p("keys of any type", D(1.0, 2.0) in any, DId(D(1.0, 2.0)) in any, OneOwn(Own(2000000000, 7)) in any, OwnId(Own(2000000000, 7)) in any, (1.0 to 2.0) in any, OneD(d) in any)
}
