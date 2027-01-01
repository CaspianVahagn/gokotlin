// P-871: `by lazy` in a companion object: computed with the first read, in a companion that is initialised at once and in one that runs code at its first use
interface Named { val name: String }
fun eff(): Int { println("eff"); return 1 }
fun mode(): LazyThreadSafetyMode { println("mode"); return LazyThreadSafetyMode.NONE }
class A { companion object : Named { override val name by lazy { println("n"); "nm" } ; private val p by lazy { 3 } ; fun pp() = p + 1; val nul: String? by lazy { null }; var cnt = 0; val ls: List<Int> by lazy { cnt++; listOf(1, 2) } } 
  val viaThis get() = ls.size }
class B { companion object { val before = eff(); val lz by lazy { println("lz"); before + 1 }; val after = eff() ; init { println("init") } } }
class M { companion object { val lz by lazy(mode()) { println("lzm"); 2 } } }
enum class E(val c: Int) { X(1), Y(2); companion object { private val byC by lazy { entries.associateBy { it.c } }; fun of(c: Int) = byC[c] } }
interface I { companion object { val d by lazy { 5 } } }
class T { companion object { var n = 0; val x by lazy { n++; if (n < 2) throw IllegalStateException("once"); n } } }
class G<Q> { companion object { val m by lazy { mutableMapOf<String, Int>() } } }
sealed class S { data class L(val x: Int) : S(); companion object { val def: S by lazy { L(1) } } }
object O { val q by lazy { A.ls.sum() } }
class Outer { class In { companion object { val v by lazy { "in" } } } }
val top = A.ls.size
class Q { companion object { val a by lazy { b + 1 }; val b by lazy { 1 } } }
fun main() {
    println("start"); println(A.name); println((A as Named).name); val n: Named = A; println(n.name); println(A.pp()); println(A.nul); println(A.ls); println(A.cnt); println(A().viaThis)
    println("B"); println(B.lz); println(B.lz); println("M"); println(M.lz); println(E.of(2)); println(I.d)
    try { T.x } catch (e: IllegalStateException) { println(e.message) }; println(T.x); G.m["a"] = 1; println(G.m); println(S.def); println(O.q); println(Outer.In.v); println(top); println(Q.a)
    val r = A::ls; println(r.get().size); println("${A.ls.map { it + A.cnt }} ${with(A) { ls.size }}"); A.ls.forEach { print(it) }; println()
    println(if (B.lz > 1) A.name else "no")
}
