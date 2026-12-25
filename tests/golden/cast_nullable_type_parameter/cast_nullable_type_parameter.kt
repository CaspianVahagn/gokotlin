// P-582: a cast of an `Any?` to a type parameter whose argument is a nullable type; the expected output is that of JVM Kotlin
interface P<T> { fun next(): T }
data class D(val n: Int)
enum class E { A, B }
@JvmInline value class V(val s: String)
open class Base(val k: Int) { override fun toString() = "Base$k" }
class Sub(k: Int) : Base(k)
interface Sh { fun a(): Int }
class Sq(val s: Int) : Sh { override fun a() = s * s; override fun toString() = "Sq$s" }

class Q<T>(val x: Any?) : P<T?> { override fun next(): T? = x as T? }
class QN<T>(val x: Any?) : P<T?> { override fun next(): T? = x as T }
class QS<T>(val x: Any?, val d: List<T?>) { fun f(): T? = x as? T ; fun g(): List<T?> = d + (x as T?) }
fun <T> ext(x: Any?, l: List<T?>): T? = x as T?
fun <T> extL(x: Any?, l: List<T?>): List<T?> { val f = { y: Any? -> y as T? }; return l + f(x) }
fun <T> List<T?>.ex(x: Any?): List<T?> { val r = this.toMutableList(); r.add(x as T?); r.add(x as T); return r }
fun <T> anon(x: Any?): P<T?> = object : P<T?> { override fun next(): T? = x as T? }
fun <T> plain(x: Any?): T = x as T
fun <T> plainOpt(x: Any?): T? = x as T?
fun <T> plainSafe(x: Any?): T? = x as? T
class Cell<T>(var a: Any?) { fun get(): T = a as T; fun getN(): T? = a as T?; fun put(t: T) { a = t } }

fun t(s: String, f: () -> Any?) { println(s + ": " + try { f().toString() } catch (e: Exception) { "exc " + (e is ClassCastException || e is NullPointerException) }) }

fun main() {
    t("s") { Q<String?>("c").next() }
    t("s null") { Q<String?>(null).next() }
    t("i") { Q<Int?>(3).next() }
    t("i+") { Q<Int?>(3).next()!! + 1 }
    t("i null") { Q<Int?>(null).next() }
    t("d") { Q<D?>(D(1)).next() }
    t("d null") { Q<D?>(null).next() }
    t("e") { Q<E?>(E.B).next() }
    t("v") { Q<V?>(V("vv")).next() }
    t("v null") { Q<V?>(null).next() }
    t("sh") { Q<Sh?>(Sq(2)).next() }
    t("base") { Q<Base?>(Sub(2)).next() }
    t("any") { Q<Any?>(Sq(2)).next() }
    t("list") { Q<List<Int>?>(listOf(1, 2)).next() }
    t("listnull") { Q<List<Int>?>(null).next() }
    t("mlist") { Q<MutableList<Int>?>(mutableListOf(1, 2)).next() }
    t("wrong") { val z: Int? = Q<Int?>("x").next(); z!! + 1 }
    t("qn s") { QN<String?>("c").next() }
    t("qn null") { QN<String?>(null).next() }
    t("qn i") { QN<Int?>(5).next() }
    t("qn v") { QN<V?>(V("q")).next() }
    t("qs s") { QS<String?>("c", listOf("a", null)).f() }
    t("qs g") { QS<String?>("c", listOf("a", null)).g() }
    t("qs gi") { QS<Int?>(4, listOf(1, null)).g() }
    t("qs gn") { QS<Int?>(null, listOf(1, null)).g() }
    t("ext") { ext<String?>("c", listOf("a", null)) }
    t("extL") { extL<Int?>(7, listOf(1, null)) }
    t("ex") { listOf<Int?>(1, null).ex<Int?>(8) }
    t("exn") { listOf<Int?>(1, null).ex<Int?>(null) }
    t("anon s") { anon<String?>("z").next() }
    t("anon i") { anon<Int?>(9).next() }
    t("anon n") { anon<Int?>(null).next() }
    t("plain s") { plain<String?>("p") }
    t("plain sn") { plain<String?>(null) }
    t("plain i") { plain<Int?>(6) }
    t("plain int") { plain<Int>(6) }
    t("plain d") { plain<D?>(D(6)) }
    t("plainOpt s") { plainOpt<String?>("p") }
    t("plainOpt s2") { plainOpt<String>("p") }
    t("plainOpt i") { plainOpt<Int?>(4) }
    t("plainOpt n") { plainOpt<Int?>(null) }
    t("plainSafe s") { plainSafe<String?>("p") }
    t("plainSafe i") { plainSafe<Int?>(4) }
    t("plainSafe i2") { plainSafe<Int>(4) }
    t("cell") { val c = Cell<Int?>(null); val a = c.get(); c.put(4); val b = c.get(); c.put(null); "$a $b ${c.getN()} ${c.get()}" }
    t("cells") { val c = Cell<String?>("q"); val a = c.get(); c.put("w"); val b = c.get(); c.put(null); "$a $b ${c.getN()} ${c.get()}" }
    t("cellv") { val c = Cell<V?>(V("q")); val a = c.get(); c.put(V("w")); val b = c.get(); c.put(null); "$a $b ${c.getN()} ${c.get()}" }
}
