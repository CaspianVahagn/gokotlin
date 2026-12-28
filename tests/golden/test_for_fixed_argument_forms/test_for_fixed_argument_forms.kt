// P-785: the other forms of golden test_for_fixed_argument: more than one type parameter, `in`, a reified test, a test in a lambda, `when` with several types
open class Cell<out T>(val v: T) { override fun toString() = "Cell($v)" }
open class IntCell(val n: Int) : Cell<Int>(n)
class DeepCell(val d: Int) : IntCell(d)
class StrCell(val s: String) : Cell<String>(s)
class CountCell<T>(val n: Int, v: T) : Cell<T>(v)
class AnyCell(val k: Int, x: Any = "k") : Cell<Any>(x)
interface Two<out A, out B> { val a: A; val b: B }
class IA<B>(override val b: B) : Two<Int, B> { override val a: Int = 1 }
class BB(override val a: Any, override val b: Int) : Two<Any, Int>
interface Named { val name: String }
open class NC(override val name: String) : Cell<Int>(1), Named
interface Sink<in T> { fun put(x: T) }
class StrSink : Sink<String> { var last = ""; override fun put(x: String) { last = x } }
class AnySink : Sink<Any> { var c = 0; override fun put(x: Any) { c++ } }
fun a1(c: Cell<Any>?): String = when { c is IntCell? && c == null -> "null"; c is IntCell -> "i${c.n}"; c is AnyCell -> "a${c.k}"; else -> "o" }
fun a2(c: Cell<Any>): String = when (c) { is IntCell, is StrCell -> "x ${c.v}"; is AnyCell -> "any ${c.k}"; is CountCell -> "cnt ${c.n}"; else -> "else" }
fun a3(c: Cell<Any>): Int { val g = { if (c is DeepCell) c.d + c.n else -1 }; return g() }
fun a4(l: List<Cell<Any>>): Int = l.filterIsInstance<IntCell>().size + l.count { it is StrCell } + l.sumOf { if (it is IntCell) it.n else 1 }
inline fun <reified T> Cell<Any>.of(): Boolean = this is T
fun a5(c: Cell<Any>): String = "${c.of<IntCell>()} ${c.of<AnyCell>()}"
fun a6(c: Cell<Any>): String { if (c !is IntCell || c.n < 0) return "no"; return "yes ${c.n}" }
fun a7(t: Two<Any, Int>): String = when (t) { is BB -> "bb${t.b}"; is IA -> "ia"; else -> "?" }
fun a8(c: Cell<Any>): String = if (c is Named) c.name else "unnamed"
fun a9(c: Cell<Any>): String = if (c is NC) c.name + c.v else "unnamed"
fun b1(s: Sink<String>): String { s.put("x"); return when (s) { is StrSink -> s.last; is AnySink -> "any${s.c}"; else -> "?" } }
fun b2(c: Cell<Any>): String { val x: Any = c; return if (x is IntCell) "i${x.n}" else if (x is AnyCell) "a${x.k}" else "z" }
fun b3(c: Cell<Any>): String = try { (c as IntCell).n.toString() } catch (e: ClassCastException) { "cce" }
fun b4(c: Cell<Any>): String = (c as? IntCell)?.let { "i${it.n}" } ?: "none"
fun b5(c: Cell<Any>): String { var x: Cell<Any> = c; if (x is IntCell) return "i${x.n}"; x = AnyCell(7); return "a${x.k}" }
fun b6(c: Cell<*>): String = if (c is IntCell) "i${c.n}" else "star"
fun b7(c: Cell<Any>): Boolean = c !is IntCell
fun main() {
    val c = Cell<Any>(1); val k = AnyCell(3); val n = CountCell<Any>(4, "q")
    println(a1(null) + a1(c) + a1(k)); println(a2(c) + a2(k) + a2(n)); println(a3(c)); println(a4(listOf(c, k, n))); println(a5(c) + a5(k)); println(a6(c)); println(a7(BB("a", 2)))
    println(a8(c)); println(a9(c)); println(b1(StrSink())); println(b2(c) + b2(k)); println(b3(c)); println(b4(c)); println(b5(c)); println(b6(c) + b6(IntCell(5))); println(b7(c))
}
