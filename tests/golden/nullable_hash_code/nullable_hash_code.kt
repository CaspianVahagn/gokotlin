// P-481: `x.hashCode()` of a nullable value is 0 for null and the hash of the value otherwise.
enum class Co { RED }
data class P(val x: Int)
@JvmInline value class Vid(val n: Int)
fun <T> h(x: T): Int = x.hashCode()
fun <T> hn(x: T?): Int = x.hashCode()
class W(val a: Int?, val b: String?, val l: List<Int?>?, val p: P?) { override fun hashCode(): Int = 31 * (31 * (31 * a.hashCode() + b.hashCode()) + l.hashCode()) + p.hashCode(); override fun equals(other: Any?) = false }
fun main() {
    val i: Int? = 7; val i0: Int? = null; val s: String? = "ab"; val s0: String? = null; val d: Double? = 1.5; val b: Boolean? = true
    val lo: Long? = 1L shl 33; val ch: Char? = 'a'; val by: Byte? = 3; val fl: Float? = 2.5f; val u: UInt? = 5u; val l: List<Int>? = listOf(1, 2); val l0: List<Int>? = null
    val m: Map<String, Int?>? = mapOf("a" to null); val st: Set<Int>? = setOf(1, 2); val p: P? = P(4); val p0: P? = null; val v: Vid? = Vid(9); val v0: Vid? = null; val a: Any? = "x"; val a0: Any? = null
    println("${i.hashCode()} ${i0.hashCode()} ${s.hashCode()} ${s0.hashCode()} ${d.hashCode()} ${b.hashCode()} ${lo.hashCode()} ${ch.hashCode()} ${by.hashCode()} ${fl.hashCode()} ${u.hashCode()}")
    println("${l.hashCode()} ${l0.hashCode()} ${m.hashCode()} ${st.hashCode()} ${p.hashCode()} ${p0.hashCode()} ${v.hashCode()} ${v0.hashCode()} ${a.hashCode()} ${a0.hashCode()}")
    println("${h(i)} ${h(i0)} ${h(l0)} ${h(listOf(i0, 1))} ${hn<Int>(null)} ${hn(l)} ${h(v)} ${h(p0)}")
    println(W(1, "a", listOf(null, 2), P(3)).hashCode()); println(W(null, null, null, null).hashCode())
    println("${i?.hashCode()} ${s0?.hashCode()} ${null.hashCode()} ${(s ?: "q").hashCode()} ${listOf(i, null).hashCode()}")
    more()
    println(listOf(i, i0, 3).map { it.hashCode() }); println(5.hashCode() + "a".hashCode() + P(1).hashCode())
}
@JvmInline value class Seg(val s: String)
data class Two(val a: Int, val b: Short?)
interface Ifc
class Im(val n: Int) : Ifc { override fun hashCode() = n; override fun equals(other: Any?) = other is Im && other.n == n }
fun <T : Ifc?> hb(x: T) = x.hashCode()
fun <T : Number?> hc(x: T) = x.hashCode()
fun more() {
    val sh: Short? = -3; val sh0: Short? = null; val us: UShort? = 60000u; val ub: UByte? = 200u; val ul: ULong? = 5000000000u; val e: RuntimeException? = null
    val f: (() -> Int)? = null; val i: Ifc? = Im(8); val i0: Ifc? = null; val n: Number? = 5; val n0: Number? = null; val pr: Pair<Int, Int?>? = Pair(1, null); val sg: Seg? = Seg("ab"); val co: Co? = null
    val ar: IntArray? = null; val cm: Comparable<Int>? = 5; val tw: Two? = Two(1, null); val ne: List<List<Int>?>? = listOf(null, listOf(1))
    println("${sh.hashCode()} ${sh0.hashCode()} ${us.hashCode()} ${ub.hashCode()} ${ul.hashCode()} ${e.hashCode()} ${f.hashCode()} ${i.hashCode()} ${i0.hashCode()} ${n.hashCode()} ${n0.hashCode()}")
    println("${pr.hashCode()} ${sg.hashCode()} ${co.hashCode()} ${ar.hashCode()} ${cm.hashCode()} ${tw.hashCode()} ${ne.hashCode()} ${hb(i)} ${hb(i0)} ${hc(n)} ${hc(n0)}")
}
