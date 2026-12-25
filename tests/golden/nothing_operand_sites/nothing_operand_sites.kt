// P-496: an operand of type `Nothing` in constructors, defaults, `copy`, lambdas, loops and inlined stdlib calls
open class A(val n: Int) { init { println("A $n") } }
class B : A(fail())
class C(val k: Int) { val x: List<Int> = listOf(k, if (k > 1) fail() else 3); val y: Int = maxOf(k, k) }
class E2(val a: Int = maxOf(1, fail()))
fun fail(): Nothing = throw IllegalStateException("f")
val lz by lazy { listOf(1, fail()) }
object O { fun g(): Int = listOf(1, fail()).size }
fun h(name: String, f: () -> Any?) { try { println("$name ${f()}") } catch (e: IllegalStateException) { println("$name ! ${e.message}") } }
fun d(a: Int, b: Int = maxOf(a, fail())): Int = a + b
suspend fun nothing() {}
data class P(val a: Int, val b: String)
fun main() {
    h("B") { B() }; h("C1") { C(1).x }; h("C2") { C(2) }; h("E2") { E2() }; h("E2a") { E2(3).a }; h("lz") { lz }; h("O") { O.g() }; h("d") { d(1) }; h("d2") { d(1, 2) }
    h("copy") { P(1, "a").copy(b = fail()) }
    h("assign") { val m = mutableMapOf<String, Int>(); m["a"] = fail(); m }
    h("plus") { var i = 1; i += fail() as Int; i }
    h("try") { try { fail() } catch (e: IllegalArgumentException) { 1 } }
    h("tryv") { val v = try { listOf(1, fail()) } catch (e: IllegalStateException) { listOf(9) }; v }
    h("apply") { mutableListOf(1).apply { add(fail()) } }
    h("let") { 5.let { listOf(it, fail()) } }
    h("sc") { val s: String? = null; s?.let { listOf(it, fail()) } }
    h("sc2") { val s: String? = "q"; s?.let { listOf(it, fail()) } }
    h("forl") { for (i in listOf(1, fail())) println(i); 1 }
    h("idx") { val a = intArrayOf(1); a[fail()] }
    h("idx2") { val a = intArrayOf(1); a[0] = fail(); a }
    h("is") { (fail() as Any) is Int }
    h("cmp") { 1 < maxOf(1, fail()) }
    h("eq") { listOf(1) == listOf(fail()) }
    h("lam") { val f = { x: Int -> listOf(x, fail()) }; f(1) }
    h("ret") { listOf(1, 2).map { if (it == 2) return@map fail(); it } }
    h("buildString") { buildString { append("a"); append("${fail()}") } }
    h("seq") { sequenceOf(1, 2).map { listOf(it, fail()) }.first() }
    h("fi") { fi(listOf(1)) }; h("fj") { fj(listOf(1)) }; h("fk") { fk(listOf(1)) }; h("fl") { fl(listOf(1)) }; h("fl0") { try { fl(listOf()) } catch (e: NoSuchElementException) { 0 } }; h("fm") { fm(listOf()) }; h("fm1") { fm(listOf(1)) }
    h("first") { listOf(1).first { listOf(it, fail()).isEmpty() } }
    h("when") { when (val q = listOf(1, fail()).size) { 1 -> q; else -> 0 } }
    h("repeat") { repeat(2) { println(it); listOf(it, fail()) }; 0 }
}
fun fi(xs: List<Int>): Int = xs.first { listOf(it, fail()).isEmpty() }
fun fj(xs: List<Int>): Int { val v = xs.first { listOf(it, fail()).isEmpty() }; println("dead"); return v + 1 }
fun fk(xs: List<Int>): Int { var v = 1; v = xs.first { listOf(it, fail()).isEmpty() }; return v }
fun fl(xs: List<Int>): String { if (xs.isEmpty()) { val v = xs.first { listOf(it, fail()).isEmpty() }; println(v) }; return "end" }
fun fm(xs: List<Int>): Int? = xs.firstOrNull { listOf(it, fail()).isEmpty() }
