// P-864: a value class over a nullable list, map, set or array is a value also when it holds null: in a `T`, an `Any?`, a list, a map, `==`, `toString`.
value class L(val v: List<Int>?)
value class M(val v: Map<String, Int>?)
value class S(val v: Set<Int>?)
value class A(val v: Array<Int>?)
value class I(val v: Int?)
value class T(val v: String?)
fun <T> isNull(t: T) = t == null
fun <T> eqAny(t: T, o: Any?) = t == o
fun <T> text(t: T) = "$t"
fun <T> ident(t: T): T = t
fun <T> orElse(t: T?, d: T): T = t ?: d
fun anyNull(x: Any?) = x == null
fun va(vararg xs: Any?) = xs.map { it == null }
fun <T> vt(vararg xs: T) = xs.map { it == null }
data class Row(val l: L, val m: M?, val a: Any?)
class Box<T>(val v: T)
fun one(n: String, x: Any?) { println("$n any ${x == null} $x ${x.toString()} is L ${x is L} is M ${x is M} is S ${x is S}") }
fun kind(x: Any?) = when (x) { null -> "null"; is L -> "L ${x.v == null}"; is M -> "M ${x.v == null}"; is S -> "S ${x.v == null}"; else -> "other" }
fun mk(b: Boolean): L? = if (b) L(null) else null
fun main() {
    println("isNull ${isNull(L(null))} ${isNull(M(null))} ${isNull(S(null))} ${isNull(A(null))} ${isNull(I(null))} ${isNull(T(null))}")
    println("isNull full ${isNull(L(listOf(1)))} ${isNull(L(listOf()))} ${isNull(M(mapOf()))} ${isNull(S(setOf()))}")
    println("text ${text(L(null))} ${text(M(null))} ${text(S(null))} ${text(L(listOf()))} ${text(M(mapOf()))} ${text(S(setOf(1)))}")
    println("any ${anyNull(L(null))} ${anyNull(M(null))} ${anyNull(S(null))}")
    one("L", L(null)); one("M", M(null)); one("S", S(null)); one("L[]", L(listOf()))
    println(kind(L(null)) + kind(M(null)) + kind(S(null)) + kind(L(listOf(1))))
    println("va ${va(L(null), M(null), S(null), null)}")
    println("vt ${vt(L(null), L(listOf(2)))}")
    val l = listOf(L(null), L(listOf()), L(listOf(1)))
    println("$l ${l.contains(L(null))} ${l.indexOf(L(listOf()))} ${l == listOf(L(null), L(listOf()), L(listOf(1)))}")
    val la: List<Any?> = l
    println("la $la ${la.map { it == null }} ${la.contains(L(null))} ${la[0] == L(null)} ${la[0] == L(listOf())}")
    val mm = mapOf("a" to L(null)); println("$mm ${mm["a"] == null} ${mm["b"] == null} ${mm["a"] == L(null)}")
    val ma: Map<String, Any?> = mm.mapValues<String, L, Any?> { it.value }; println("$ma ${ma["a"] == null}")
    val p = L(null) to M(null); println("$p ${p.first == L(null)} ${p == (L(null) to M(null))} ${p == (L(listOf()) to M(null))}")
    println("eq ${L(null) == L(null)} ${L(null) == L(listOf())} ${eqAny(L(null), L(null))} ${eqAny(L(null), null)} ${eqAny(L(null), L(listOf()))} ${eqAny(L(null), M(null))}")
    println("eq ${M(null) == M(null)} ${M(null) == M(mapOf())} ${eqAny(M(null), M(null))} ${eqAny(S(null), S(setOf()))}")
    println("hash ${L(null).hashCode()} ${M(null).hashCode()} ${S(null).hashCode()} ${L(listOf(1)).hashCode() == listOf(1).hashCode()}")
    val r = Row(L(null), M(null), L(null)); println("$r ${r == Row(L(null), M(null), L(null))} ${r == Row(L(null), null, L(null))} ${r.m == null} ${r.a == null}")
    val r2 = Row(L(null), null, S(null)); println("$r2 ${r2.m == null} ${r2.a == null}")
    val b = Box(L(null)); println("${b.v == null} ${b.v}")
    val n = mk(true); val n2 = mk(false); println("$n $n2 ${n == null} ${n2 == null} ${n == n2} ${n == L(null)} ${isNull(n)} ${isNull(n2)} ${anyNull(n)} ${anyNull(n2)}")
    println("orElse ${orElse(n, L(listOf(9)))} ${orElse(n2, L(listOf(9)))} ${ident(L(null))} ${ident(n)} ${ident(n2)}")
    val ln = listOf<L?>(L(null), null); println("$ln ${ln.map { it == null }} ${ln.filterNotNull()} ${ln.contains(null)} ${ln.indexOf(null)}")
    val x: Any? = L(null); val y = x as L; println("${y.v == null} ${(x as? L) == null} ${(x as? M) == null} ${x.hashCode()} ${x == L(null)} ${x == null}")
    println(l.firstOrNull { it.v == null } == null)
    println(l.map { it as Any? }.count { it == null })
    val ml = mutableListOf<Any?>(); ml.add(L(null)); ml += M(null); println("$ml ${ml.map { it == null }}")
    val ar = arrayOf(L(null), L(null)); println("${ar.toList()} ${ar[0] == ar[1]} ${ar.contains(L(null))}")
    val aa = arrayOf<Any?>(L(null), null); println("${aa.toList()} ${aa[0] == null}")
    val f: () -> Any? = { L(null) }; println("${f()} ${f() == null}")
    val res = runCatching { L(null) }; println("$res ${res.getOrNull() == null} ${res.getOrNull()}")
    println(L(null).let { it }.toString() + L(null).run { v == null })
    val t: Triple<Any?, L, L?> = Triple(L(null), L(null), L(null)); println("$t ${t.first == null} ${t.third == null}")
}
