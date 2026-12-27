// P-666: the same in the subject of a when, a type test, a comparison with null, a component nobody reads, the arguments of inlined functions.

sealed interface Sh
class Ci(val r: Int) : Sh
class Sq(val s: Int) : Sh
enum class En { A, B }
data class P(val a: String, val b: Int)
fun t(label: String, f: () -> Unit) { try { f(); println("$label none") } catch (e: Exception) { println("$label not set") } }
fun eff(): Int { println("eff"); return 1 }
inline fun <reified T> isIt(x: Any): Boolean = x is T
inline fun ign(vararg xs: Any, f: () -> Int): Int = f()
inline fun two(a: String, b: Int): Int = b
inline fun <T> T.chk(p: (T) -> Boolean): Int = if (p(this)) 1 else 2
class Holder { lateinit var cb: () -> Unit; lateinit var m: Map<String, Int>
    fun x() { cb }
    fun y() { m }
    init { try { m } catch (e: Exception) { println("init not set") } }
}
fun main() {
    lateinit var s: String
    lateinit var sh: Sh
    lateinit var f: (Int) -> Int
    lateinit var xs: List<Int>
    lateinit var m: MutableMap<String, Int>
    lateinit var ys: MutableList<Int>
    lateinit var arr: Array<String>
    lateinit var ba: ByteArray
    lateinit var en: En
    lateinit var p: P
    t("when else") { when (s) { else -> println("e") } }
    t("when") { when (s) { "a" -> println("a"); else -> println("e") } }
    t("when type") { when (sh) { is Ci -> println("c"); is Sq -> println("q") } }
    t("when value") { val v = when (s) { "a" -> 1; else -> 2 } }
    t("when sh2") { when (sh) { is Sh -> println("c") } }
    t("fun null") { println(f == null) }
    t("fun") { f }
    t("list") { xs }
    t("list null") { println(xs == null) }
    t("map") { m }
    t("mlist") { ys }
    t("arr") { arr }
    t("arr null") { println(arr == null) }
    t("ba") { ba }
    t("ba is") { println(ba is ByteArray) }
    t("en") { en }
    t("enum when") { when (en) { En.A -> {}; En.B -> {} } }
    t("isIt") { println(isIt<String>(s)) }
    t("isIt2") { println(isIt<Int>(s)) }
    t("ign") { println(ign(s, eff()) { 3 }) }
    t("two") { println(two(s, eff())) }
    t("chk") { println(s.chk { true }) }
    t("destr") { val (_, b) = P(s, 2); println(b) }
    t("destr2") { val (_, b) = s to 3; println(b) }
    t("pair") { (s to 1).second }
    t("inst") { P(s, 1) }
    t("cmp") { s == "a" }
    t("cmp2") { s < "b" }
    t("not") { !(s == "a") }
    t("list lit") { listOf(s) }
    t("for each") { listOf(1).forEach { s } }
    t("map each") { listOf(1).map { s }; println("mapped") }
    t("require") { requireNotNull(s) }
    t("bang") { s!! }
    t("len") { s.length }
    t("copy") { val z = p; z }
    t("ret") { fun q(): Unit { s }; q() }
    t("lam") { val l = { s }; l() }
    t("take") { s.takeIf { true } }
    t("sc") { s?.let { println("x") } }
    t("sc2") { s?.length }
    t("runc") { println(runCatching { s }.isFailure) }
    t("holder") { Holder().x() }
    t("holder2") { Holder().y() }
    t("ifexpr") { val v = if (eff() == 1) s else "z" }
    t("lock") { val u = run { eff(); s } }
}
