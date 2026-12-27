// P-704: a == b calls the equals of the program when b is a null value (not the literal null)
class E(val id: Int) { override fun equals(other: Any?): Boolean { println("E$id equals $other"); return other is E && other.id == id }; override fun hashCode() = 0; override fun toString() = "E" }
class Yes { override fun equals(other: Any?) = other == null; override fun hashCode() = 1 }
class Quiet(val x: Int, val s: String?) { override fun equals(other: Any?): Boolean { if (this === other) return true; if (other !is Quiet) return false; return x == other.x && s == other.s }; override fun hashCode() = x }
class Quiet2(val x: Int) { override fun equals(other: Any?) = (other as? Quiet2)?.x == x; override fun hashCode() = x }
class Quiet3(val x: Int) { override fun equals(other: Any?): Boolean = when (other) { is Quiet3 -> other.x == x; null -> false; else -> false }; override fun hashCode() = x }
class Maybe(val x: Int?) { override fun equals(other: Any?) = (other as? Maybe)?.x == x; override fun hashCode() = x ?: 0 }
class Cast(val x: Int) { override fun equals(other: Any?) = (other as Cast).x == x; override fun hashCode() = x }
open class Base { override fun equals(other: Any?): Boolean { println("Base equals $other"); return this === other }; override fun hashCode() = 3 }
class Derived : Base()
class Over : Base() { override fun equals(other: Any?) = other is Over && super.equals(other) }
interface Named { val name: String }
class N(override val name: String) : Named { override fun equals(other: Any?): Boolean { println("N equals $other"); return other is N && other.name == name }; override fun hashCode() = 5 }
data class D(val e: E?, val n: Int)
inline fun <T> eq(a: T, b: T) = a == b
inline fun <T> ne(a: T, b: T) = a != b
inline fun <T> isNull(a: T) = a == null
fun <T> geq(a: T, b: T) = a == b
fun <T : Named> beq(a: T, b: T?) = a == b
fun any(a: Any?, b: Any?) = a == b
fun <T> none(): T? = null
fun main() {
    val e: E? = E(1); val z: E? = null; val s = E(2)
    println("1 ${e == z}"); println("2 ${s == z}"); println("3 ${z == e}"); println("4 ${z == z}"); println("5 ${e != z}"); println("6 ${s == s}")
    println("literal"); println(e == null); println(s != null); println(isNull(e))
    println("inline"); println(eq(e, null)); println(eq<Any?>(E(3), null)); println(eq(null, e)); println(ne(s, null)); println(eq<Any?>(null, null)); println(eq(s, z))
    println("generic"); println(geq(e, null)); println(geq<Any?>(E(4), null)); println(geq(null, e)); println(geq("a", null)); println(geq<Any?>(listOf(1), null)); println(geq<List<Int>?>(null, emptyList()))
    println("any"); println(any(E(5), null)); println(any(null, E(5))); println(any(null, null)); println(any(1, null)); println(any("x", "x")); println(any(E(5), 3)); println(any(Quiet(1, null), null))
    val i: Int? = null; val a: Any = E(6); println(a == i); println(a == none<String>()); println(a.equals(null)); println(s.equals(null)); println(s.equals(z)); val nn = null; println(s == nn)
    println("true for null"); val y = Yes(); val w: Yes? = null; println(y == w); println(w == y); println(any(y, null)); println(y != w); println(y == null)
    println("quiet"); val q: Quiet? = Quiet(1, null); val qn: Quiet? = null; println(q == qn); println(q == Quiet(1, null)); println(q == Quiet(1, "s"))
    val q2: Quiet2? = Quiet2(1); val q2n: Quiet2? = null; println(q2 == q2n); val q3 = Quiet3(1); val q3n: Quiet3? = null; println(q3 == q3n)
    val m = Maybe(null); val mn: Maybe? = null; println(m == mn); println(Maybe(1) == mn)
    try { val c: Cast? = null; println(Cast(1) == c) } catch (x: NullPointerException) { println("npe") }
    println("sub"); val b: Base = Derived(); val bn: Base? = null; println(b == bn); val d: Derived? = Derived(); val dn: Derived? = null; println(d == dn); val o: Over? = Over(); val on: Over? = null; println(o == on); println(b == b)
    println("interface"); val n: Named = N("n"); val nz: Named? = null; println(n == nz); println(beq(N("m"), null)); println(beq(n, nz)); println(n.equals(nz))
    println("data"); println(D(E(7), 1) == D(null, 1)); println(D(null, 1) == D(E(7), 1)); println(D(null, 1) == D(null, 1)); val dz: D? = null; println(D(null, 1) == dz)
    println("when"); println(when (s) { z -> "z"; else -> "else" }); val obj = object { override fun equals(other: Any?): Boolean { println("obj $other"); return true }; override fun hashCode() = 0 }; println(obj == none<Any>())
}
