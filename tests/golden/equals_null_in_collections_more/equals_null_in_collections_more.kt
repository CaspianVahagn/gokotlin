// P-712: the same with elements of another type than the collection, type parameters, arrays in arrays, lists as keys, LinkedHashMap, literals of null and top-level values
// top-level values compare before main
val early = listOf(Yes(9)) == listOf<Yes?>(null)
class Yes(val n: Int, val h: Int = 0) {
    override fun equals(other: Any?): Boolean { print(" $n.eq($other)"); return other == null || other is Yes && n == other.n }
    override fun hashCode() = h
    override fun toString() = "Y$n"
}
class Quiet(val n: Int) { override fun equals(other: Any?) = other is Quiet && other.n == n; override fun hashCode() = n; override fun toString() = "Q$n" }
data class D(val a: List<Yes?>, val m: Map<Int, Yes?>)
data class N(val a: Yes?, val q: Quiet?)
class Box<T>(var v: T?) { fun has(x: T?) = v == x; fun isNone() = v == null }
class Fnd<T> { fun find(xs: List<T>, x: T) = xs.indexOf(x) }
sealed interface S { data class A(val y: Yes?) : S; data object B : S }
fun hidden(): Any = object { override fun equals(other: Any?): Boolean { print(" obj.eq($other)"); return true }; override fun hashCode() = 0; override fun toString() = "obj" }
fun <T> genNull(a: T) = a == null
fun <T> genWhen(a: T) = when (a) { null -> "null"; else -> "some" }
inline fun <T> inlNull(a: T) = a == null
inline fun <reified T> Iterable<T>.cnt(x: T) = count { it == x }
var c = 0
fun t(name: String, f: () -> Any?) { c++; print("$c $name:"); val r = try { f() } catch (e: Throwable) { "other" }; println(" -> $r") }
fun main() {
    println(" early $early")
    val y = Yes(1); val z = Yes(2); val n1: Yes? = null; val ya: Any = y; val yn: Any? = y
    t("wide contains") { listOf<Int?>(null, 1).contains(yn) }
    t("wide contains2") { listOf<Int?>(null, 1).contains(yn) }
    t("wide contains none") { listOf<Int?>(3).contains(yn) }
    t("wide indexOf") { listOf<String?>("a", null).indexOf(yn) }
    t("wide last") { listOf<String?>("a", null).lastIndexOf(yn) }
    t("wide remove") { val m = mutableListOf<String?>("a", null); "${m.remove(yn)} $m" }
    t("wide array") { arrayOf<String?>("a", null).contains(yn) }
    t("wide seq") { sequenceOf<String?>("a", null).contains(yn) }
    t("wide value") { mapOf<Int, String?>(1 to null).containsValue(yn) }
    t("wide nn") { listOf("a").contains(yn) }
    t("wide class") { listOf<Quiet?>(null).contains(yn) }
    t("wide yes") { listOf<Yes?>(null).contains(yn) }
    t("wide yes2") { listOf<Yes?>(null).contains(null as Any?) }
    t("gen null") { "${genNull<Any?>(y)} ${genNull(n1)} ${genNull(y)}" }
    t("gen when") { genWhen<Any?>(y) + genWhen(y) + genWhen(n1) }
    t("inl null") { "${inlNull<Any?>(y)} ${inlNull(y)}" }
    t("literal") { "${ya == null} ${yn == null} ${y == null} ${null == yn}" }
    t("box has") { Box(y).has(null) }
    t("box has any") { Box<Any>(y).has(null) }
    t("box none") { Box(y).isNone() }
    t("box int") { "${Box(1).has(null)} ${Box<Int>(null).has(null)}" }
    t("box find") { Fnd<Yes?>().find(listOf(null), y) }
    t("box find null") { Fnd<Yes?>().find(listOf(y, null), null) }
    t("cnt") { listOf(null, z).cnt(y) }
    t("cnt null") { listOf(y, z).cnt(null) }
    t("cnt n1") { listOf(y, z).cnt(n1) }
    t("data list") { D(listOf(y), mapOf(1 to y)) == D(listOf(null), mapOf(1 to null)) }
    t("data map missing") { D(listOf(), mapOf(1 to y)) == D(listOf(), mapOf(2 to y)) }
    t("data map size") { D(listOf(), mapOf(1 to y)) == D(listOf(), mapOf()) }
    t("n") { "${N(y, null) == N(null, null)} ${N(y, Quiet(1)) == N(null, null)} ${N(null, Quiet(1)) == N(y, Quiet(1))}" }
    t("sealed") { val a: S = S.A(y); val b: S = S.A(null); "${a == b} ${b == a} ${a == S.B}" }
    t("hidden") { listOf<Any?>(hidden()) == listOf<Any?>(null) }
    t("hidden contains") { listOf<Any?>(null).contains(hidden()) }
    t("deep") { arrayOf(arrayOf<Yes?>(y)).contentDeepEquals(arrayOf(arrayOf<Yes?>(null))) }
    t("deep nulls") { arrayOf(arrayOf<Yes?>(null), arrayOf()).contentDeepEquals(arrayOf(arrayOf<Yes?>(null), arrayOf())) }
    t("deep list") { arrayOf(listOf<Yes?>(y)).contentDeepEquals(arrayOf(listOf<Yes?>(null))) }
    t("shallow list") { arrayOf(listOf<Yes?>(y)).contentEquals(arrayOf(listOf<Yes?>(null))) }
    t("set of lists") { val a = mutableSetOf(listOf<Yes?>(null)); val b = mutableSetOf(listOf<Yes?>(y)); "${a == b} ${b == a} ${a.contains(listOf<Yes?>(y))} ${b.contains(listOf<Yes?>(null))}" }
    t("map of lists") { val m = mutableMapOf(listOf<Yes?>(null) to 1, listOf<Yes?>(null, null) to 2); m[listOf(y)] = 3; "${m.size} ${m[listOf<Yes?>(null)]}" }
    t("linked") { linkedMapOf<Int, Yes?>(1 to y) == linkedMapOf<Int, Yes?>(1 to null) }
    t("linked map") { linkedMapOf<Int, Yes?>(1 to y) == mapOf<Int, Yes?>(1 to null) }
    t("map linked") { mapOf<Int, Yes?>(1 to null) == linkedMapOf<Int, Yes?>(1 to y) }
    t("linked missing") { linkedMapOf<Int, Yes?>(1 to y) == linkedMapOf<Int, Yes?>(2 to y) }
    t("linked values") { val m = linkedMapOf<Int, Yes?>(1 to null, 2 to z); "${m.values.contains(y)} ${m.values.remove(y)} $m" }
    t("linked containsValue") { linkedMapOf<Int, Yes?>(1 to null).containsValue(y) }
    t("linked entries") { linkedMapOf<Int, Yes?>(1 to y, 2 to y).entries == linkedMapOf<Int, Yes?>(1 to null, 2 to null).entries }
    t("nullable lists") { val a: List<Yes?>? = listOf(y); val b: List<Yes?>? = listOf(null); val d: List<Yes?>? = null; "${a == b} ${a == d} ${d == a}" }
    t("lists of nullable lists") { listOf<List<Yes?>?>(listOf(y), null) == listOf<List<Yes?>?>(listOf(null), null) }
    t("quiet") { "${listOf<Quiet?>(Quiet(1)) == listOf<Quiet?>(null)} ${listOf<Quiet?>(null).contains(Quiet(1))} ${listOf<Quiet?>(null, Quiet(1)).indexOf(Quiet(1))}" }
    t("when in") { when (y) { in listOf<Yes?>(null) -> "in"; else -> "out" } }
    t("!in") { y !in listOf<Yes?>(null) }
    t("mutable list ==") { mutableListOf<Yes?>(y) == mutableListOf<Yes?>(null) }
    t("minusElement") { listOf<Yes?>(null, z).minusElement(y) }
    t("seq minus") { sequenceOf<Yes?>(y, z).minus(n1).toList() }
    t("seq indexOf") { "${sequenceOf<Yes?>(null, z).indexOf(y)} ${sequenceOf<Yes?>(null, z).lastIndexOf(y)}" }
    t("minusAssign") { val m = mutableListOf<Yes?>(null, z); m -= y; m }
    t("minusAssign var") { var m = listOf<Yes?>(y, z); m -= n1; m }
    t("!==") { "${y === n1} ${y !== n1}" }
    t("elvis") { (if (y == n1) null else 1) ?: 2 }
    t("not in map") { mapOf<Int, Yes?>(1 to y, 2 to null) != mapOf<Int, Yes?>(1 to null, 2 to null) }
}
