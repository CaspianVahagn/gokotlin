// P-887: where the receiver of the call comes from (`with(E)`, `E.run`), code of the class itself and of its nested classes, companions that start each other, and calls as an index, an element, a default
fun log(s: String): Int { println(s); return s.length }
class G1 { companion object { init { println("G1") }; fun g(n: Int) = n } }
class G2 { companion object { init { println("G2") }; fun g(n: Int) = n; var v = 0 } }
class G3 { companion object { init { println("G3") }; fun g(n: Int) = n } }
class G4 { companion object { init { println("G4") }; fun g(n: Int) = n } }
class G5 { companion object { init { println("G5") }; fun g(n: Int) = n; val f: (Int) -> Int = { it * 2 } } }
class G6 { companion object { init { println("G6") }; fun make() = G6() }; fun m(n: Int) = n }
class G7(val a: Int) { companion object { init { println("G7") }; fun g(n: Int) = n }; constructor(s: String) : this(g(log(s))) }
open class H1(val n: Int); class G8 : H1(g(log("own super"))) { companion object { init { println("G8") }; fun g(n: Int) = n } }
class G9 { companion object { init { println("G9") }; fun g(n: Int) = n }; enum class In { A { override fun x() = g(log("in entry")) }; abstract fun x(): Int }; object Ob { fun y() = g(log("in object")) } }
class J1 { companion object { init { println("J1 ${J2.g(log("cycle"))}") }; fun g(n: Int) = n } }
class J2 { companion object { init { println("J2 ${J1.g(log("back"))}") }; fun g(n: Int) = n } }
class K1 { companion object { init { println("K1") }; fun g(f: () -> Int) = 1; fun h(a: Any?) = a } }
class K2 { companion object { init { println("K2") }; fun g(f: () -> Int) = 1; fun h(a: Any?) = a } }
class K3 { companion object { init { println("K3") }; fun g(n: Int) = n } }
class K4 { companion object { init { println("K4") }; fun g(n: Int) = n } }
class K5 { companion object { init { println("K5") }; fun g(n: Int) = n } }
class K6 { companion object { init { println("K6") }; fun g(n: Int) = n } }
class K7 { companion object { init { println("K7") }; fun cmp(a: Int, b: Int) = a - b; var on = false } }
class K8 { companion object { init { println("K8") }; fun g(n: Int) = listOf(n, n + 1) } }
class K9 { companion object { init { println("K9") }; fun p(n: Int) = Pair(n, n) } }
class L1 { companion object { init { println("L1") }; fun g(n: Int) = n } }
class L2 { companion object { init { println("L2") }; fun g(n: Int) = n } }
data class D(val a: Int, val b: Int = L1.g(log("dd")))
fun lam(): () -> Int { log("lam made"); return { 1 } }
fun nul(s: String?): String? = s
fun main() {
    println(with(G1) { g(log("with")) }); println(G2.run { v = log("run"); g(log("run g")) }); println(G3.let { it.g(log("let")) }); G4.apply { g(log("apply")) }
    println(G5.f(log("f")))
    println(G6.make().m(log("m")))
    println(G7("g7").a); println(G8().n); println(G9.In.A.x()); println(G9.Ob.y())
    println(J1.g(log("j1")))
    println(K1.g(lam())); K2.h(null ?: log("h"))
    val a = intArrayOf(1, 2, 3); a[K3.g(log("idx"))  - 3] = log("val"); println(a.toList())
    val m = mutableMapOf<String, Int>(); m["k${K4.g(log("key"))}"] = K5.g(log("mv")); println(m)
    val s: String? = nul("x"); println(s?.let { K6.g(log(it)) } ?: 0)
    K7.on = log("on") > 1; if (K7.cmp(log("c1"), log("c22")) < 0) println("less")
    for (x in K8.g(log("for"))) println(x)
    val (p, q) = K9.p(log("pair")); println("$p $q")
    println(D(1)); println(D(1).copy(a = 2))
    val lz = lazy { L2.g(log("lazy")) }; println("made"); println(lz.value)
    println(arrayOf(1, 2).sortedWith(Comparator { x, y -> K7.cmp(x, y) }))
    val arr = Array(2) { L2.g(log("arr$it")) }; println(arr.size)
    throwing()
}
fun throwing() { val r = runCatching { K3.g(log("rc")) }; println(r.getOrNull()); println(generateSequence(1) { if (it < 3) K4.g(it + 1) else null }.toList()) }
