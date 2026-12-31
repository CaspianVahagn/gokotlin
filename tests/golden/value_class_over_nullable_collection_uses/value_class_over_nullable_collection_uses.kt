// P-864: the value class that holds null as a nullable `T?`, behind an interface, in a cast and through the functions of the standard library.
value class L(val v: List<Int>?)
value class M(val v: Map<String, Int>?)
value class S(val v: Set<Int>?)
value class O(val l: L)
value class ON(val l: L?)
value class A(val v: Array<Int>?)
value class B(val v: IntArray?)
interface Named { fun n(): String }
value class LN(val v: List<Int>?) : Named { override fun n() = "n" + v }
fun <T> isNull(t: T) = t == null
fun <T> eq(a: T, b: T) = a == b
fun <T> same(a: T, b: T) = a === b
fun <T : Any> nn(t: T?) = t!!
fun <T> cast(x: Any?): T = x as T
inline fun <reified T> isT(x: Any?) = x is T
inline fun <reified T> asT(x: Any?) = x as? T
fun <T> opt(t: T, b: Boolean): T? = if (b) t else null
class G<T>(var t: T) { var o: T? = null; fun put(x: T?) { o = x }; fun d(x: T) = o ?: x; override fun toString() = "G($t,$o)"; fun isN() = o == null }
data class DG<T>(val t: T, val u: T?)
sealed interface R<out T>; data class Ok<T>(val v: T) : R<T>; object No : R<Nothing>
fun iface(n: Named?) = if (n == null) "null" else n.n() + n.toString()
fun def(x: Any? = L(null)) = "$x ${x == null}"
fun main() {
    println("${O(L(null))} ${isNull(O(L(null)))} ${eq(O(L(null)), O(L(listOf())))} ${eq(O(L(null)), O(L(null)))} ${O(L(null)).hashCode()}")
    println("${ON(null)} ${ON(L(null))} ${isNull(ON(null))} ${ON(null) == ON(L(null))} ${eq(ON(null), ON(L(null)))} ${listOf(ON(null), ON(L(null)))}")
    println("${isNull(A(null))} ${isNull(B(null))} ${listOf(A(null))} ${listOf(B(null))} ${eq(A(null), A(null))} ${eq(B(null), B(intArrayOf()))} ${B(null).hashCode()}")
    println("${eq(L(null), L(null))} ${eq(L(null), L(listOf()))} ${eq<L?>(L(null), null)} ${eq<Any?>(L(null), null)} ${eq<List<Int>?>(null, listOf())}")
    println("${nn(L(null))} ${nn<L>(opt(L(null), true))}")
    println("${opt(L(null), true)} ${opt(L(null), false)} ${opt(L(null), true) == null} ${opt(L(null), false) == null}")
    println(cast<L>(L(null))); println(cast<L?>(null)); try { val l: L = cast(null); println(l) } catch (e: NullPointerException) { println("NPE") }
    println("${isT<L>(L(null))} ${isT<L?>(null)} ${isT<L>(null)} ${isT<M>(L(null))} ${asT<L>(L(null))} ${asT<L>(null)} ${asT<L>(L(null)) == null}")
    val g = G(L(null)); println("$g ${g.isN()}"); g.put(L(null)); println("$g ${g.isN()} ${g.d(L(listOf(3)))} ${g.o == null} ${g.o}"); g.put(null); println("$g ${g.isN()} ${g.d(L(listOf(3)))}")
    println("${DG(L(null), null)} ${DG(L(null), L(null))} ${DG(L(null), null) == DG(L(null), L(null))} ${DG(L(null), L(null)) == DG(L(null), L(null))} ${DG(L(null), null).hashCode()}")
    val r: R<L> = Ok(L(null)); println("$r ${(r as Ok).v == null}"); val ra: R<Any?> = Ok<Any?>(L(null)); println("$ra ${(ra as Ok).v == null}")
    println(iface(LN(null))); val ln: LN? = null; println(iface(ln)); val ln2: LN? = LN(null); println(iface(ln2)); println(listOf<Named>(LN(null)))
    println(def()); println(def(null)); println(def(S(null)))
    val c = L(null); val f = { x: Any? -> x == null }; println(f(c)); val h: (L) -> Any? = { it }; println("${h(c)} ${h(c) == null}")
    val w: Any? = when ("ab".length) { 2 -> c; else -> null }; println("$w ${w == null}"); val e: Any? = (null as L?) ?: c; println("$e ${e == null}")
    val t: Any? = try { c } catch (e: Exception) { null }; println("$t ${t == null}")
    println(listOf(c).map { it.v ?: listOf(7) }); println(listOf(c, null).mapNotNull { it }); println(listOf(c).firstOrNull()); println(listOf(c).firstOrNull() == null); println(listOf<L>().firstOrNull())
    println(listOf<L>().firstOrNull() == null); println(sequenceOf(c).map { it }.toList()); println(listOf(c).zip(listOf(M(null)))); println(listOf(c).withIndex().toList())
    val ma = mutableMapOf<String, L>(); println(ma.getOrPut("a") { L(null) }); println(ma.getOrPut("a") { L(listOf(1)) }); println(ma["b"]); println(ma["a"]); println(ma.getOrElse("a") { L(listOf(4)) }); println(ma.remove("a")); println(ma.remove("a"))
    println(mapOf("k" to L(null)).entries.first()); println(mapOf("k" to L(null)).values.toList()); println(mapOf<String, Any?>("k" to L(null), "n" to null).toList().sortedBy { it.first })
    println(c.let { it }); println(c.takeIf { true }); println(c.takeIf { true } == null); println(c.takeIf { false }); println(c.also { })
    println(buildList<Any?> { add(c); add(null) }); println(listOf<Any?>(c, null).filterNotNull().size); println(listOf<Any?>(c, null).indexOf(null)); println(listOf<Any?>(c, null).lastIndexOf(c)); println(listOfNotNull(c, null, c).size)
    val arr = arrayOfNulls<L>(2); arr[0] = c; println(arr.toList()); println(arr[0] == null); println(arr[1] == null); println(arr.filterNotNull())
    println(listOf(listOf(c), listOf(L(listOf())))); println(listOf(listOf(c)) == listOf(listOf(L(null)))); println(listOf(listOf(c)) == listOf(listOf(L(listOf())))); println(listOf(listOf(c)).hashCode())
    println(requireNotNull(c as Any?)); println(checkNotNull<L>(c)); println(maxOf(1, 2)); println(listOf(c).fold(0 as Any?) { _, x -> x }); println(listOf(c).joinToString()); println(listOf(c).first() == c); println(listOf(c).single()); println(mapOf(1 to c)); println(mapOf(1 to c) == mapOf(1 to L(listOf()))); println(mapOf(1 to c) == mapOf(1 to L(null)))
    println(StringBuilder().append(c).append(c as Any?).toString()); println("x".plus(c)); println(listOf(c) + L(null) + listOf(c)); println((listOf(c) - L(null)).size); println(lazy { c }.value); println(Triple(c, null, c)); println(Pair<Any?, Any?>(c, null)); println((c to c).toList()); println(c.toString().length)
}
