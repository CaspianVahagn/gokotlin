// P-582: null, the other forms of one value (a MutableList as a List, a value class, a function) and casts of a `T?`; the expected output is that of JVM Kotlin
interface P<T> { fun next(): T }
class D(val n: Int) { override fun toString() = "D$n" }
@JvmInline value class V(val s: String)
@JvmInline value class V2(val s: List<Int>)
enum class E { A, B }
fun t(s: String, f: () -> Any?) { println(s + ": " + try { f().toString() } catch (e: ClassCastException) { "cce" } catch (e: NullPointerException) { "npe" }) }
fun <T> nn(a: T?): T = a as T
fun <T : Any> nb(a: Any?): T = a as T
fun <T : Any> nbq(a: Any?): T? = a as T?
fun <T : Any> nbo(a: T?): T = a as T
fun <T> nl(a: T?, l: List<T?>): T = a as T
fun <T> same(a: T): T = a as T
fun <T> plain(x: Any?): T = x as T
fun <T> safe(x: Any?): T? = x as? T
fun <T> elv(x: Any?, d: T): T = (x as T?) ?: d
fun <T> lst(xs: List<Any?>): List<T> = xs.map { it as T }
fun <T> lstn(xs: List<Any?>): List<T?> = xs.map { it as T? }
class Lz<T>(val f: () -> T) { private var v: T? = null; private var has = false; val value: T get() { if (!has) { v = f(); has = true }; return v as T } }
class Box<T>(private val slot: Any?) { val v: T get() = slot as T; val f: () -> T = { slot as T } }
inline fun <reified T> isT(x: Any?): Boolean = x is T
inline fun <reified T> isTn(x: Any?): Boolean = x is T?
inline fun <reified T> asT(x: Any?): T = x as T
inline fun <reified T> asTn(x: Any?): T? = x as T?
inline fun <reified T> asTs(x: Any?): T? = x as? T
fun main() {
  t("nn s") { nn<String?>("a") }; t("nn sn") { nn<String?>(null) }; t("nn i") { nn<Int?>(null) }; t("nn d") { nn<D>(null) }; t("nn d1") { nn<D>(D(1)) }; t("nn i1") { nn<Int>(1) }
  t("nb d") { nb<D>(null) }; t("nb i") { nb<Int>(null) }; t("nb d1") { nb<D>(D(1)) }; t("nbq") { nbq<D>(null) }; t("nbq") { nbq<Int>(3) }; t("nbq") { nbq<Int>(null) }
  t("nbo") { nbo<D>(null) }; t("nbo") { nbo<Int>(4) }
  t("nl") { nl<Int?>(null, listOf(1, null)) }; t("nl") { nl<Int?>(3, listOf(1, null)) }; t("nl") { nl<D?>(null, listOf()) }
  t("same") { same<Int?>(null) }; t("same") { same<Int?>(4) }; t("same") { same<V?>(V("a")) }; t("same") { same<V>(V("a")) }

  t("list") { plain<List<Int>>(listOf(1, 2)) }; t("mlist as list") { plain<List<Int>>(mutableListOf(1, 2)) }; t("mlist as list?") { plain<List<Int>?>(mutableListOf(1, 2)) }
  t("mlist") { plain<MutableList<Int>>(mutableListOf(1, 2)) }
  t("safe mlist as list") { safe<List<Int>>(mutableListOf(1, 2)) }
  t("map") { plain<Map<String, Int>>(mapOf("a" to 1)) }; t("map?") { plain<Map<String, Int>?>(null) }
  t("set") { plain<Set<Int>>(setOf(1)) }
  t("v2") { plain<V2?>(V2(listOf(1))) }; t("v2n") { plain<V2?>(null) }; t("v2p") { plain<V2>(V2(listOf(1))) }
  t("ex") { plain<Exception?>(null) }; t("fn") { plain<(() -> Int)?>({ 3 })!!() }; t("fnn") { plain<(() -> Int)?>(null) }
  t("lng") { plain<Long?>(3L)!! + 1 }; t("dbl") { plain<Double?>(3.5)!! + 1 }; t("chr") { plain<Char?>('c') }; t("bool") { plain<Boolean?>(true) }; t("byte") { plain<Byte?>(3.toByte()) }
  t("ba") { plain<ByteArray?>(byteArrayOf(1, 2))!!.size }; t("ban") { plain<ByteArray?>(null) }
  t("pair") { plain<Pair<Int, Int>?>(1 to 2) }
  t("elv") { elv<Int?>(null, 3) }; t("elv") { elv<Int>(null, 3) }; t("elv") { elv<Int?>(4, 3) }; t("elv") { elv<String?>("q", "z") }
  t("lst") { lst<String?>(listOf("a", null)) }; t("lst") { lst<Int?>(listOf(1, null)) }; t("lst") { lst<Int>(listOf(1, 2)) }
  t("lstn") { lstn<String?>(listOf("a", null)) }; t("lstn") { lstn<D?>(listOf(D(1), null)) }
  t("lz") { Lz<Int?> { null }.value }; t("lz") { Lz<Int?> { 4 }.value }; t("lz") { Lz<String> { "s" }.value }; t("lz") { Lz<D?> { null }.value }
  t("box") { Box<Int?>(3).v }; t("box") { Box<Int?>(null).v }; t("box") { Box<Int?>(3).f() }; t("box") { Box<E?>(E.A).f() }
  t("isT") { "" + isT<String?>("a") + isT<String?>(null) + isT<String>(null) + isT<Int?>("a") + isTn<Int>(null) + isTn<Int>(3) + isT<D?>(null) + isT<V?>(V("a")) + isT<E?>(E.A) + isTn<D>(D(1)) + isT<E>(E.A) + isTn<Any>(E.A) }
  t("asT") { "" + asT<String?>("a") + asT<String?>(null) + asT<Int?>(3) + asTn<Int>(null) + asTn<Int>(3) + asT<V?>(V("a")) + asT<D?>(null) + asTs<Int?>("a") + asTs<Int?>(4) + asTs<V>(V("k")) + asT<E?>(E.B) + asTs<E>(E.B) + asTn<V>(V("n")) + asT<V>(V("n")) + asT<D?>(D(8)) }
  t("asTw") { asT<Int?>("a") }; t("asTw") { asT<Int>(null) }
  t("wrong") { val s: String? = plain<String?>(3); s!!.length }
  t("wrong") { val s: D? = plain<D?>(3); s!!.n }
}
