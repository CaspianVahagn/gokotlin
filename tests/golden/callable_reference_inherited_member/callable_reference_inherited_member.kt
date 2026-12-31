// P-865: a reference to a member that a class of the program only inherits: `compareTo` of an enum or of a `Comparable` interface, `equals`, `hashCode`, `toString`.
enum class Level { LOW, MID, HIGH; }
enum class Op(val s: Int) { ADD(1) { override fun f() = 2 }, SUB(2) { override fun f() = 3 }; abstract fun f(): Int }
class P(val x: Int)
data class D(val x: Int)
interface Shape : Comparable<Shape> { val a: Int }
class Sq(override val a: Int) : Shape { override fun compareTo(other: Shape) = a - other.a }
abstract class Abs : Comparable<Abs> { abstract val a: Int }
class Im(override val a: Int) : Abs() { override fun compareTo(other: Abs) = a - other.a }
open class Base(val a: Int) : Comparable<Base> { override fun compareTo(other: Base) = a - other.a }
class Der(a: Int) : Base(a)
object Ob
interface N
class NI : N { override fun toString() = "NI" }
fun enumcmp() {
    val f = Level.MID::compareTo
    println(f(Level.LOW))
    println(f(Level.HIGH))
}
fun enumcmpu() {
    val f: (Level, Level) -> Int = Level::compareTo
    println(f(Level.LOW, Level.HIGH))
    println(Level.entries.map(Level.MID::compareTo))
    println(Level.entries.sortedWith(Level::compareTo))
}
fun enumeq() {
    val f = Level.MID::equals
    println(f(Level.LOW))
    println(f(Level.MID))
    println(f(null))
}
fun enumhash() {
    val f = Level.MID::hashCode
    println(f() == Level.MID.hashCode())
}
fun enumstr() {
    val f = Level.MID::toString
    println(f())
    println(Level.entries.map(Level::toString))
    println(Level.entries.map(Level::name))
    println(Level.entries.map(Level::ordinal))
    val g = Level.MID::name
    println(g())
}
fun opcmp() {
    val f = Op.ADD::compareTo
    println(f(Op.SUB))
    val g = Op.ADD::f
    println(g())
    val h = Op.SUB::toString
    println(h())
}
fun nullenum() {
    var l = Level.LOW
    val f = l::compareTo
    l = Level.HIGH
    println(f(Level.MID))
    val g: (Level) -> Int = Level.MID::compareTo
    println(listOf(Level.HIGH, Level.LOW).map(g))
    fun ap(h: (Level, Level) -> Int) = h(Level.LOW, Level.MID)
    println(ap(Level::compareTo))
    println(Level.entries.sortedWith(Comparator(Level::compareTo)))
}
fun shape() {
    val s: Shape = Sq(2)
    val f = s::compareTo
    println(f(Sq(3)))
    val g: (Shape, Shape) -> Int = Shape::compareTo
    println(g(Sq(3), Sq(1)))
}
fun abs() {
    val s: Abs = Im(2)
    val f = s::compareTo
    println(f(Im(3)))
    val g: (Abs, Abs) -> Int = Abs::compareTo
    println(g(Im(3), Im(1)))
}
fun der() {
    val s = Der(2)
    val f = s::compareTo
    println(f(Der(3)))
    val g: (Der, Base) -> Int = Der::compareTo
    println(g(Der(3), Der(1)))
}
fun ptostr() {
    val p = P(1)
    val f = p::equals
    println(f(p))
    println(f(P(1)))
    val h = p::hashCode
    println(h() == p.hashCode())
    val t = p::toString
    println(t() == p.toString())
}
fun dtostr() {
    val p = D(1)
    val f = p::equals
    println(f(D(1)))
    println(f(null))
    val h = p::hashCode
    println(h())
    val t = p::toString
    println(t())
    println(listOf(p).map(D::toString))
}
fun ob() {
    val t = Ob::equals
    println(t(Ob))
    val h = Ob::hashCode
    println(h() == Ob.hashCode())
}
fun nn() {
    val n: N = NI()
    val t = n::toString
    println(t())
    val e = n::equals
    println(e(n))
    val h = n::hashCode
    println(h() == n.hashCode())
    println(listOf<N>(NI()).map(N::toString))
    println(listOf(NI()).map(NI::toString))
}
fun anyr() {
    val n: Any = 5
    val t = n::toString
    println(t())
    val e = n::equals
    println(e(5))
    val h = n::hashCode
    println(h())
    val q: Any? = null
    val z = q::toString
    println(z())
    println(listOf(1, "a").map(Any::toString))
    println(listOf(1, 2).map(Int::toString))
    val i = 5
    val cc: Comparable<Int> = 5
    val ccc = cc::compareTo
    println(ccc(3));
}
fun main() { enumcmp(); enumcmpu(); enumeq(); enumhash(); enumstr(); opcmp(); nullenum(); shape(); abs(); der(); ptostr(); dtostr(); ob(); nn(); anyr() }
