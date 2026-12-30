// P-837: a parameter of the type `Any?` of an inline function is its argument, a type test, a comparison, an entry: `it == 7` compares two types that have nothing in common.
sealed interface Sh
class Sq : Sh
data class Ci(val r: Int) : Sh
enum class C { A, B }
@JvmInline value class V(val n: Int)
val sh: Sh = Sq()
var cnt = 0
fun next(): Int { cnt++; return cnt }
inline fun smart(f: (Any?) -> Unit) { f(sh is Sq) }
inline fun ap(x: Any?, f: (Any?) -> Unit) { f(x) }
inline fun apA(x: Any, f: (Any) -> Unit) { f(x) }
inline fun eq(x: Any?, y: Any?) = x == y
inline fun ne(x: Any?, y: Any?) = x != y
inline fun <T> eqT(x: T, y: T) = x == y
inline fun kind(x: Any?): String = when (x) { 7 -> "seven"; true -> "true"; "s" -> "s"; null -> "null"; is Int -> "int"; else -> "else" }
fun early(): String { smart { if (it == 7) return "never" }; return "end" }
fun early2(a: Int, b: Int): String { ap(a < b) { if (it == 7) return "never" }; ap(a == b) { if (it == "x") return "never" }; ap(!(a > b)) { if (it == true) return "yes" }; return "end" }
fun values() {
    val a = next(); val b = next(); val s = "s$a"; val x: Any = Ci(a)
    println("1 ${early()} ${early2(a, b)} ${early2(b, a)}")
    smart { println("2 ${it == 7} ${it == true} ${it == "x"} ${it == null} ${it != 7} ${7 == it} ${it == 7L} ${it == 7.0} ${it == 'c'}") }
    ap(a < b) { println("3 ${it == 7} ${it == true} ${it == a} ${it == s} ${a == it} ${it == listOf(1)} ${it == C.A} ${it == V(1)} ${it == Ci(1)} ${it == (1 to 2)}") }
    ap(a == b) { println("4 ${it == 7} ${it == false} ${it != a} ${it is Boolean} ${it is Int} ${it is String}") }
    ap(!(a == b)) { println("5 ${it == 7} ${it == true} ${it == null}") }
    ap(a + b) { println("6 ${it == 3} ${it == true} ${it == "3"} ${it == 3L} ${it == 3.0}") }
    ap("x$a") { println("7 ${it == "x1"} ${it == 1} ${it == 'x'}") }
    ap(x is Ci) { println("8 ${it == 7} ${it == true}") }
    ap(x !is Ci) { println("9 ${it == 7} ${it == false}") }
    ap(x as? Ci) { println("10 ${it == 7} ${it == Ci(1)}") }
    ap(x as Ci) { println("11 ${it == 7} ${it == Ci(1)}") }
    ap(C.A) { println("12 ${it == 7} ${it == C.A} ${it == C.B} ${it == V(0)} ${it == 0}") }
    ap(V(a)) { println("13 ${it == 1} ${it == V(1)}") }
    ap(listOf(a)) { println("14 ${it == 1} ${it == listOf(1)} ${it == listOf("1")} ${it == setOf(1)}") }
    ap(a in listOf(1)) { println("15 ${it == 1} ${it == true}") }
    ap(a in 1..3) { println("16 ${it == 1} ${it == true}") }
    ap(a < b && b < a) { println("17 ${it == 1} ${it == false}") }
    ap(if (a < b) 1 else null) { println("18 ${it == 1} ${it == false} ${it == null}") }
    ap(null) { println("19 ${it == 1} ${it == null}") }
    ap(next()) { println("20 ${it == true} ${it == 3} $cnt") }
    ap(next() < 2) { println("21 ${it == 7} $cnt") }
    apA(a < b) { println("22 ${it == 7} ${it == true}") }
    println("23 ${eq(a < b, 7)} ${eq(a, "s")} ${eq(a, a)} ${ne(a < b, 7)} ${eq(a < b, null)} ${eq(null, a)} ${eq(next(), next() > 1)} $cnt")
    println("24 ${eqT<Any>(a, "x")} ${eqT<Any?>(a < b, 7)} ${eqT<Any?>(a < b, true)} ${eqT<Comparable<*>>(1, "a")}")
    println("25 ${kind(a < b)} ${kind(7)} ${kind(a + 6)} ${kind(a)} ${kind("s")} ${kind(s)} ${kind(null)} ${kind(x is Ci)} ${kind(1.5)}")
    ap(a.toLong()) { println("26 ${it == 1} ${it == 1L} ${it == a}") }
    ap(a.toDouble()) { println("27 ${it == 1} ${it == 1.0} ${it == true}") }
    ap('c') { println("28 ${it == 'c'} ${it == 99}") }
    ap(a) { p -> ap(b < a) { q -> println("30 ${p == q} ${q == p} ${p != q}") } }
}
inline fun <R> apR(x: Any?, f: (Any?) -> R): R = f(x)
class W(val v: Any?) { inline fun on(f: (Any?) -> Unit) { f(v is Sq) }; inline fun with(x: Any?): Boolean = x == 7 }
inline fun W.ext(f: Any?.() -> Boolean): Boolean = (v is Sq).f()
fun bool(n: Boolean?): String { ap(n) { if (it == 7) return "7"; if (it == true) return "t" }; return "e" }
fun int(n: Int?): String { ap(n) { if (it == true) return "7"; if (it == 5) return "5" }; return "e" }
fun forms() {
    W(sh).on { println("f1 ${it == 7} ${it == true}") }
    println("f2 ${W(1).with(sh is Sq)} ${W(1).with(7)} ${W(1).with(1 < 2)}")
    println("f3 ${W(sh).ext { this == 7 }} ${W(sh).ext { this == true }}")
    println("f4 ${bool(null)} ${bool(true)} ${bool(false)} ${int(null)} ${int(5)}")
    println("f5 ${apR(sh is Sq) { if (it == 7) "a" else "b" }} ${apR(sh is Sq) { it != 7 }} ${apR(sh !is Sq) { x -> { x == 7 } }()}")
    listOf<Any?>(sh is Sq, 7).forEach { println("f6 ${it == 7} ${it == true}") }
    println("f7 ${(sh is Sq).let { v: Any? -> v == 7 }} ${(sh is Sq).let { v: Any -> v == 7 }} ${(1 < 2).run { this as Any == 7 }}")
    println("f8 ${listOf(sh is Sq).map { v: Any? -> v == 7 }} ${listOf(1).any { v: Any? -> v == "a" }} ${listOf(1).count { v: Any? -> v == true }}")
    var c = 0; while (true) { ap(sh is Sq) { if (it == 7) return; c++ }; if (c > 2) break }; println("f9 $c")
    ap(sh is Sq) { if (it == 7) println("fno") else println("f10 yes") }
    ap(sh is Sq) { println("f11 " + when { it == 7 -> "a"; it == true -> "b"; else -> "c" }) }
    ap(sh is Sq) { println("f12 " + when (it) { 7 -> "a"; false -> "b"; else -> "c" }) }
    ap(sh is Sq) { val r = it == 7 || it == "x"; val q = it == 7 && it == true; println("f13 $r $q") }
    ap(sh is Sq) { println("f14 ${it.hashCode()} $it ${it.toString()} ${it?.equals(7)} ${it?.equals(true)}") }
    ap(sh is Sq) { println("f15 ${listOf(it, 7).contains(7)}") }
}

fun kinds(n: Int) {
    val p: Pair<Int, String>? = if (n == 1) n to "a" else null; val e = mapOf(1 to n).entries.first(); val w = IndexedValue(1, n)
    val l: List<Int>? = if (n == 2) listOf(n) else null; val c: Comparable<Int> = n; val o: Int? = if (n == 1) n else null
    println("k1 ${eq(p, 1)} ${eq(1, p)} ${eq(p, 1 to "a")} ${eq(p, e)} ${eq(p, w)} ${eq(p, l)} ${eq(l, o)} ${eq(o, l)}")
    println("k2 ${eq(e, 1)} ${eq(e, w)} ${eq(w, "s")} ${eq(e, mapOf(1 to 1).entries.first())} ${eq(e, p)} ${eq(w, IndexedValue(1, 1))}")
    println("k3 ${eq(c, n)} ${eq(n, c)} ${eq(c, 1L)} ${eq(c, o)} ${eq(c, "a")} ${eq(Unit, n)} ${eq(V(n), e)} ${eq(V(n), C.A)} ${eq(Unit, Unit)}")
    println("k4 ${eq(Loud(1), n)} ${eq(Loud(1), p)} ${eq(n, Loud(1))} ${eq(p, Loud(1))} ${ne(V(n), Loud(1))} ${eq(Loud(1), V(n))}")
    println("k5 ${eq(StringBuilder("a"), "a")} ${eq("a", StringBuilder("a"))} ${eq({ 1 }, 1)} ${eq(sequenceOf(1), listOf(1))} ${eq(intArrayOf(1), 1)}")
}

class Loud(val n: Int) {
    override fun equals(other: Any?): Boolean { print("equals "); return other == null || other is Int }
    override fun hashCode() = n
}

fun main() {
    values()
    forms()
    kinds(1)
    kinds(2)
}
