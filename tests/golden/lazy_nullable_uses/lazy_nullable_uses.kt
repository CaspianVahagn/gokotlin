// P-874: `Lazy` in data classes, enums, objects, companions, `vararg`, `lateinit` and with a wider type
interface Sh
class Sq(val n: Int) : Sh { override fun toString() = "Sq$n" }
data class D(val l: Lazy<Int>?, val k: Int = 1)
class L { lateinit var l: Lazy<Int>; val p: Lazy<String>? by lazy { lazy { "in" } } }
inline fun <reified T> mk(crossinline f: () -> T): Lazy<T>? = lazy { f() }
fun def(l: Lazy<Int>? = null, vararg ls: Lazy<Int>?) = println("$l ${ls.toList()}")
fun t(l: Lazy<Int>?): Int = when { l == null -> 0; l.isInitialized() -> 1; else -> 2 }
enum class E(val l: Lazy<Int>?) { A(lazy { 4 }), B(null) }
object O { val l: Lazy<Int>? = lazy { println("O"); 1 }; val v by lazy { 3 } }
class CC { companion object { val l: Lazy<Int>? = lazy { 9 }; val none: Lazy<Int>? = null } }
fun main() {
    val a = lazy { 1 }
    println(D(a) == D(a)); println(D(a) == D(lazy { 1 })); println(D(null) == D(null)); println(D(null)); println(D(a)); a.value; println(D(a)); println(D(a).copy(l = null)); println(D(a).hashCode() == D(a).hashCode())
    val l = L(); l.l = lazy { 5 }; println(l.l); println(l.l.value); println(l.p); println(l.p?.value); println(l.p)
    println(mk { 4 }?.value); println(mk { Sq(2) })
    def(); def(a, null, a); println(t(null)); println(t(a)); println(t(lazy { 1 }))
    println(E.A.l); println(E.B.l); println(E.A.l?.value); println(E.A.l)
    println(O.l); println(O.l?.value); println(O.v); println(CC.l); println(CC.none); println(CC.l!!.value)
    val w: List<Lazy<Sh>> = listOf(lazy { Sq(7) }); println(w); println(w[0].value); println(w)
    val f: (Lazy<Int>?) -> String = { "$it" }; println(f(null)); println(f(a))
    val g = fun(): Lazy<Int>? { return null }; println(g())
    val sb = StringBuilder(); sb.append(a); sb.append(a as Any); println(sb); println("x".plus(a)); println(listOf(a, a).joinToString("|")); println(a.let { it.toString().length })
    try { error("m $a") } catch (e: Exception) { println(e.message) }
    val sq = lazy { Sq(3) }; val v: Lazy<Sh> = sq; println(v.isInitialized()); sq.value; println(v.isInitialized()); println(v); println(v.value === sq.value)
    println(listOf(a).contains(a)); println(mutableListOf<Lazy<Int>?>(a, null).indexOf(null)); print(a); print(D(null).l); println()
    val n: Lazy<Int>? = a; if (n != null && n.isInitialized()) println(n.value + 1); println(n ?: 3); println(listOfNotNull(n, null)); println(n.hashCode() == a.hashCode())
    println(Result.success(a)); println(if (a.value > 3) a else null); var z = if (a.value > 0) a else null; println(z); z = null; println(z); require(z == null) { "$z" }
}
