// P-857: `sequence + set` of elements that Go does not compare, and the parameters of inline functions
data class D(val a: Int)
interface Shape { fun area(): Int }
class Sq(val side: Int) : Shape { override fun area() = side * side; override fun toString() = "Sq($side)" }
class K(val k: Int) { override fun equals(other: Any?) = other is K && other.k == k; override fun hashCode() = k; override fun toString() = "K$k" }
inline fun <T> iarr(a: Sequence<T>, s: Array<out T>): Sequence<T> = a + s
inline fun <T> imset(a: Sequence<T>, s: MutableSet<T>): Sequence<T> = a + s
inline fun <T> ilist(a: Sequence<T>, s: List<T>): Sequence<T> = a + s
inline fun <T> iseq(a: Sequence<T>, s: Sequence<T>, f: (Sequence<T>) -> Unit) { f(a + s); f(s + a) }
fun main() {
    val b: Sequence<Any> = sequenceOf("x")
    val ks = setOf(K(1), K(1), K(2))
    println((sequenceOf(K(0)) + ks).toList().sortedBy { it.k }); println((b + ks).toList().map { it.toString() }.sorted())
    val lists = mutableSetOf(listOf(1)); val s = sequenceOf(listOf(0)) + lists; lists.add(listOf(2)); println(s.toList().sortedBy { it.sum() })
    println(lists.asSequence().map { it.size }.toList())
    val shapes = setOf<Shape>(Sq(3)); println((sequenceOf<Shape>(Sq(1)) + shapes).toList()); println((sequenceOf(Sq(1)) + shapes).toList())
    val ar = arrayOf(1, 2)
    println(iarr(b, ar).toList()); println(iarr(sequenceOf(0), ar).toList())
    val ms = mutableSetOf(3); println(imset(sequenceOf(0), ms).toList())
    val ln = listOf(1, 2); val lnn = listOf(1, null); println(ilist(b, ln).toList());
    iseq(b, sequenceOf(1)) { println(it.toList()) }
    val ad = ArrayDeque(listOf(6)); println((b + ad).toList()); println((sequenceOf<Int?>(null) + ad).toList())
    println((b + ln.filter { it > 1 }).toList()); println((b + ln.toMutableList()).toList()); println((b + ln.map { it.toDouble() }).toList())
    println((b + "a,b".split(",")).toList())
    println((sequenceOf('a') + "bc".toList()).toList())
    println((sequenceOf(1L) + listOf(2, 3)).toList())
    val e: Sequence<Any> = if (ln.size > 1) sequenceOf(1) + listOf("a") else b + 1
    println(e.toList())
}
