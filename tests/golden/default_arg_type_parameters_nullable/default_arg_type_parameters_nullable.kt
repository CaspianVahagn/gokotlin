// P-585: a default argument that reads a `T?` field or parameter of the declaration, at a call that has the type argument (`q.copy(a = 1)` of a `q: Q<Int>`)
class C(val n: Int) { override fun toString() = "C$n" }
enum class E { A, B }
@JvmInline value class V(val s: String)
@JvmInline value class V2(val s: List<Int>)
data class Q<T>(val a: T?, var b: T?, val s: String = "$b", val l: List<Any?> = listOf<Any?>(b), val e: Boolean = b == null)
data class Two<A, B>(val a: A?, val b: B?, val c: A)
open class Src<T>(val v: T?, val d: T) {
    open fun self(x: T? = v): T? = x
    fun hand(n: Int = 1, x: T? = self(v)): String = "$n$x"
    fun elv(x: T = v ?: d): T = x
    fun isn(b: Boolean = v == null, t: String = "<$v>", l: List<Any?> = listOf<Any?>(v, d)): String = "$b$t$l"
    fun par(p: T?, q: T? = p, r: String = "$q", s: T = q ?: d): String = "$p$q$r$s"
}
class Sub(v: Int?) : Src<Int>(v, 7) { override fun self(x: Int?): Int? = if (x == null) null else x + 100 }
class SubG<K>(v: K?, d: K) : Src<K>(v, d)
class Ct<T>(val x: T?, val y: T? = x, val z: String = "$x|$y", val q: Q<T> = Q(x, y))
fun <T> fn(x: T?, y: T? = x, z: Boolean = y == null, q: Q<T> = Q(x, y)): String = "$x$y$z$q"
fun <T> Src<T>.ext(x: T? = v, y: T = v ?: d, t: String = "$v"): String = "$x$y$t"
fun <T> Q<T>.cp(x: T? = b, y: Q<T> = copy(a = b)): String = "$x$y"
fun <T> Q<T>.cp2(n: T?): Q<T> = copy(b = n)
fun <T> all(v: T?, w: T, x: T?): String {
    val s = Src(v, w); val q = Q(v, x)
    return s.self().toString() + s.hand() + s.elv() + s.isn() + s.par(x) + s.ext() + q.copy(a = x) + q.copy(b = null) + q.copy() + q.cp() + q.cp2(x) + Ct(v).z + Ct(v).q + fn(v)
}
fun intQ(q: Q<Int>) = "" + q.copy(a = listOf(9).getOrNull(0)) + q.copy(b = 4) + q.copy(a = null) + q.copy() + q.cp() + q.cp2(8) + q.copy(s = "z").b
data class N<T>(val a: T?, var b: T?, val l: List<T?> = listOf(b), val s: String = "$b")
fun main() {
    println("" + N<Int?>(1, null).copy(a = listOf(9).getOrNull(0)) + N<Int?>(1, 2).copy() + N<String?>("a", "b").copy(a = null) + N<C?>(C(1), null).copy(b = C(2)) + N<E?>(null, E.A).copy() + N<V?>(V("a"), null).copy(b = V("b")))
    println(intQ(Q(1, null))); println(intQ(Q(null, 2)))
    val s = Src(3, 4); println(s.self().toString() + s.hand() + s.hand(2) + s.elv() + s.isn() + s.par(5) + s.par(null) + s.ext())
    val z = Src<Int>(null, 4); println(z.self().toString() + z.hand() + z.elv() + z.isn() + z.par(null) + z.ext())
    val u = Sub(1); println(u.self().toString() + u.hand() + u.elv() + u.isn() + u.ext() + (u as Src<Int>).self()); println("" + SubG("k", "d").self() + SubG<String>(null, "d").ext() + SubG(E.A, E.B).self())
    println("" + Q("a", null).copy(a = "b") + Q("a", "x").copy() + Q<String>(null, "c").copy(b = null))
    println("" + Q(C(1), null).copy(a = C(2)) + Q(C(1), C(3)).copy() + Q(E.A, null).copy(b = E.B) + Q(E.A, E.B).copy(a = null))
    println("" + Q(V("a"), null).copy(b = V("b")) + Q(V("a"), V("q")).copy(a = null) + Q(V2(listOf(1)), null).copy() + Q(V2(listOf(1)), V2(listOf(2))).copy(a = null))
    println("" + Q<Int?>(1, null).copy(a = null) + Q<Int?>(1, 2).copy() + Q<String?>("a", "b").copy(a = null) + Q<List<Int>>(listOf(1), null).copy() + Q<List<Int>>(null, listOf(1)).copy())
    println("" + Two(1, "a", 2).copy(c = 3) + Two<Int, String>(null, null, 2).copy(a = 5) + Two(C(1), E.A, C(2)).copy(b = null) + Two(Q(1, 2), 1.5, Q(3, null)).copy())
    println("" + Ct(1).z + Ct<Int>(null).z + Ct("s", null).z + Ct(C(1)).q + Ct(1).q + Ct(V("v")).q + Ct<Int?>(3).q)
    println(fn(1) + fn<Int>(null) + fn("a", "b") + fn(C(4)) + fn(E.A, null) + fn<Int?>(1) + fn(V("v")))
    println(all(1, 2, 3)); println(all<Int>(null, 2, null)); println(all("a", "b", null)); println(all(C(1), C(2), C(3))); println(all(E.A, E.B, null)); println(all(V("a"), V("b"), null)); println(all<Int?>(null, 2, 3))
    val r = Src(V("a"), V("b")); println(r.self().toString() + r.hand() + r.elv() + r.isn() + r.par(null) + r.ext()); val t = Src(C(1), C(2)); println(t.self().toString() + t.hand() + t.elv() + t.isn() + t.par(null) + t.ext())
}
