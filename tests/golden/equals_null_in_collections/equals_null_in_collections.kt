// P-712: the elements that a collection, a pair, an array or a data class compares reach the equals of the program for null, on the side that JVM Kotlin asks
import kotlin.test.*
open class Yes(val n: Int, val h: Int = 0) {
    override fun equals(other: Any?): Boolean { print(" $n.eq($other)"); return other == null || other is Yes && n == other.n }
    override fun hashCode() = h
    override fun toString() = "Y$n"
}
data class D(val a: Yes?, val b: Int = 1)
data class G<T>(val a: T)
interface Shape
class Sq : Shape { override fun equals(other: Any?): Boolean { print(" Sq.eq($other)"); return other == null }; override fun hashCode() = 0; override fun toString() = "Sq" }
class Plain
enum class Color { RED }
var c = 0
fun t(name: String, f: () -> Any?) { c++; print("$c $name:"); val r = try { f() } catch (e: Throwable) { if (e is AssertionError) "AssertionError" else "other" }; println(" -> $r") }
fun <T> gl(a: List<T>, b: List<T>) = a == b
fun <T> gc(a: List<T>, b: T) = b in a
fun <T> gi(a: List<T>, b: T) = a.indexOf(b)
fun main() {
    val y = Yes(1); val z = Yes(2)
    val ny: List<Yes?> = listOf(null, z); val yy: List<Yes?> = listOf(y, z)
    val n1: Yes? = null
    t("list ==") { yy == ny }
    t("list == rev") { ny == yy }
    t("list == nn") { listOf(y, z) == ny }
    t("list any") { listOf<Any?>(y, z) == ny }
    t("list any2") { listOf<Any?>(y, z) == listOf<Any?>(null, z) }
    t("list iface") { listOf<Shape?>(Sq()) == listOf<Shape?>(null) }
    t("list plain") { listOf<Plain?>(Plain()) == listOf<Plain?>(null) }
    t("as any") { (yy as Any) == (ny as Any) }
    t("generic list") { gl(yy, ny) }
    t("generic list shape") { gl(listOf<Shape?>(Sq()), listOf<Shape?>(null)) }
    t("nested") { listOf(yy) == listOf(ny) }
    t("contains") { ny.contains(y) }
    t("contains null") { yy.contains(null) }
    t("contains n1") { yy.contains(n1) }
    t("contains nn") { listOf(y, z).contains(n1) }
    t("indexOf") { ny.indexOf(y) }
    t("indexOf null") { yy.indexOf(n1) }
    t("lastIndexOf") { listOf(null, z, null).lastIndexOf(y) }
    t("contains any") { listOf<Any?>(null, 1).contains(y) }
    t("contains any null") { listOf<Any?>(y, 1).contains(n1) }
    t("contains single") { listOf<Yes?>(null).contains(y) }
    t("contains iface") { listOf<Shape?>(null).contains(Sq()) }
    t("contains gen") { gc(ny, y) }
    t("contains gen null") { gc(yy, null) }
    t("indexOf gen") { gi(ny, y) }
    t("order non-null contains") { listOf(z, z).contains(y) }
    t("order non-null indexOf any") { listOf<Any>(z, z).indexOf(y) }
    t("order non-null last") { listOf(z, y).lastIndexOf(y) }
    t("remove") { val m = mutableListOf(null, z); "${m.remove(y)} $m" }
    t("remove null") { val m = mutableListOf(y, null); "${m.remove(n1)} $m" }
    t("remove any") { val m = mutableListOf<Any?>(null, z); "${m.remove(y)} $m" }
    t("removeAll") { val m = mutableListOf<Yes?>(y, z); "${m.removeAll(listOf<Yes?>(null))} $m" }
    t("removeAll2") { val m = mutableListOf<Yes?>(null, z); "${m.removeAll(listOf(y))} $m" }
    t("retainAll") { val m = mutableListOf<Yes?>(y, z); "${m.retainAll(listOf<Yes?>(null))} $m" }
    t("minus") { listOf(null, z) - y }
    t("minus null") { listOf(y, z, null) - n1 }
    t("minus list") { listOf(y, z, null) - listOf<Yes?>(null, null) }
    t("array contains") { arrayOf(null, z).contains(y) }
    t("array contains null") { arrayOf(y, null).contains(n1) }
    t("array indexOf") { arrayOf(null, z).indexOf(y) }
    t("array last") { arrayOf(null, z).lastIndexOf(y) }
    t("contentEquals") { arrayOf<Yes?>(y).contentEquals(arrayOf<Yes?>(null)) }
    t("contentEquals rev") { arrayOf<Yes?>(null).contentEquals(arrayOf<Yes?>(y)) }
    t("contentEquals any") { arrayOf<Any?>(y).contentEquals(arrayOf<Any?>(null)) }
    t("contentDeep") { arrayOf<Any?>(y).contentDeepEquals(arrayOf<Any?>(null)) }
    t("contentDeep nn") { arrayOf<Any?>(y).contentDeepEquals(arrayOf<Any?>(z)) }
    t("pair") { Pair(y, 1) == Pair(n1, 1) }
    t("pair rev") { Pair(n1, 1) == Pair(y, 1) }
    t("pair2") { (1 to y) == (1 to null) }
    t("triple") { Triple(1, y, 2) == Triple(1, n1, 2) }
    t("triple rev") { Triple(1, n1, 2) == Triple(1, y, 2) }
    t("data") { D(y) == D(null) }
    t("data rev") { D(null) == D(y) }
    t("data gen") { G<Yes?>(y) == G<Yes?>(null) }
    t("data gen any") { G<Any?>(y) == G<Any?>(null) }
    t("data gen list") { G<List<Yes?>>(yy) == G<List<Yes?>>(ny) }
    t("data as any") { (D(y) as Any) == (D(null) as Any) }
    t("data list") { listOf(D(y)) == listOf(D(null)) }
    t("map ==") { mapOf(1 to y) == mapOf(1 to null) }
    t("map == rev") { mapOf<Int, Yes?>(1 to null) == mapOf<Int, Yes?>(1 to y) }
    t("map missing") { mapOf(1 to y) == mapOf(3 to z) }
    t("map containsValue") { mapOf<Int, Yes?>(1 to null).containsValue(y) }
    t("seq contains") { sequenceOf<Yes?>(null).contains(y) }
    t("assertContains") { assertContains(ny, y) }
    t("deque") { val q = ArrayDeque<Yes?>(listOf(null, z)); "${q.contains(y)} ${q.indexOf(y)}" }
    t("deque remove") { val q = ArrayDeque<Yes?>(listOf(null, z)); "${q.remove(y)} $q" }
    t("deque ==") { ArrayDeque<Yes?>(listOf(y)) == ArrayDeque<Yes?>(listOf(null)) }
    t("containsAll") { ny.containsAll(listOf(y)) }
    t("equals()") { yy.equals(ny) }
    t("entries") { mapOf(1 to y, 2 to y).entries == mapOf(1 to null, 2 to null).entries }
    t("iterable") { yy.asIterable().contains(null) }
    t("collection") { val q: Collection<Yes?> = ny; q.contains(y) }
    t("enum") { listOf<Any?>(Color.RED) == listOf<Any?>(null) }
    t("startsWith fold") { ny.count { it == y } }
    t("enum") { listOf<Any?>(Color.RED) == listOf<Any?>(null) }
    t("elementwise") { listOf(y) == listOf(Yes(1)) }
    t("sublist") { yy.subList(0, 1) == ny.subList(0, 1) }
    t("zip") { yy.zip<Yes?, Yes?>(ny) == ny.zip<Yes?, Yes?>(yy) }
    t("sameclass hash") { yy.hashCode() == ny.hashCode() }
}
