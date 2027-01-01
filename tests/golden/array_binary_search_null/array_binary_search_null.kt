// P-877: `binarySearch` of an array compares with `compareTo`, so a null that it meets throws; the one of a list has nulls first
class V(val n: Int) : Comparable<V> { override fun compareTo(other: V) = n.compareTo(other.n) }
enum class E { A, B, C }
fun nul() = null
fun no(name: String, f: () -> Any?) = println("$name " + try { f() } catch (e: NullPointerException) { "NPE" })
fun <T : Comparable<T>> find(a: Array<T>, x: T) = a.binarySearch(x)
fun main() {
    no("string") { arrayOf("a").binarySearch(null) }; no("int") { arrayOf(1, 2).binarySearch(null) }; no("class") { arrayOf(V(1)).binarySearch(null) }; no("enum") { arrayOf(E.A).binarySearch(null) }
    no("empty") { arrayOf<String>().binarySearch(null) }; no("filtered") { arrayOf(1).filter { false }.toTypedArray().binarySearch(null) }; no("no range") { arrayOf("a").binarySearch(null, 0, 0) }
    val s: String? = null; no("variable") { arrayOf("a").binarySearch(s) }; val n = null; no("untyped") { arrayOf("a").binarySearch(n) }; no("call") { arrayOf("a").binarySearch(nul()) }
    val t: String? = "b"; no("not null") { arrayOf("a", "b", "c").binarySearch(t) }; val i: Int? = 5; no("absent") { arrayOf(1, 3).binarySearch(i) }; no("first") { arrayOf(1, 3).binarySearch(-1 as Int?) }
    no("null element") { arrayOf<Int?>(null, 1).binarySearch(1) }; no("only null") { arrayOf<String?>(null).binarySearch(null) }; no("not met") { arrayOf<Int?>(1, 2, 3, null).binarySearch(2) }; no("met") { arrayOf<Int?>(1, 2, null).binarySearch(3) }
    no("nullable elements") { arrayOf<Int?>(1, 2, 3).binarySearch(3) }; no("classes") { arrayOf<V?>(V(1), V(4)).binarySearch(V(4)) }; no("nan") { arrayOf<Double?>(1.0, Double.NaN).binarySearch(Double.NaN) }; no("zero") { arrayOf<Double?>(-0.0, 0.0).binarySearch(0.0) }
    no("generic") { find(arrayOf("a", "b"), "b") }; no("as a list") { arrayOf<Int?>(null, 1).asList().binarySearch(null) }; no("list") { listOf("a").binarySearch(null) }
    no("comparator") { arrayOf<Int?>(null, 1).binarySearch(null, nullsFirst<Int>()) }; no("plain") { arrayOf("a", "b").binarySearch("b") }; no("range") { try { arrayOf("a").binarySearch(null, 0, 3) } catch (e: IndexOutOfBoundsException) { "bounds" } }
    val a = arrayOf("x", "y"); val found = a.binarySearch(t); println(found); val order = arrayOf(3, 4).binarySearch(i, 1); println(order)
}
