// P-857: `sequence + collection`: a set, an array, a list and a `MutableList` (read when the sequence is walked), also of a narrower element type, also in inline functions
interface Shape { fun area(): Int }
class Sq(val side: Int) : Shape { override fun area() = side * side; override fun toString() = "Sq($side)" }
class Ci(val r: Int) : Shape { override fun area() = 3 * r; override fun toString() = "Ci($r)" }
class Bag(val n: Int) : Iterable<Int> { override fun iterator() = (1..n).toList().iterator() }
enum class E { A, B }
fun <T> gset(a: Sequence<T>, s: Set<T>): Sequence<T> = a + s
fun <T> garr(a: Sequence<T>, s: Array<out T>): Sequence<T> = a + s
fun <T> gml(a: Sequence<T>, s: MutableList<T>): Sequence<T> = a + s
inline fun <T> iset(a: Sequence<T>, s: Set<T>): Sequence<T> = a + s
inline fun <T> ilist(a: Sequence<T>, s: Collection<T>): Sequence<T> = a + s
fun va(vararg x: Int): Sequence<Any> = sequenceOf<Any>("v") + x.toList()
fun vs(vararg x: String): Sequence<Any> = sequenceOf<Any>(1) + x
fun key(x: Any?) = x.toString()
fun main() {
    val a = sequenceOf(1, 2)
    val b: Sequence<Any> = sequenceOf("x")
    val n: Sequence<Int?> = sequenceOf(null)
    val sh: Sequence<Shape> = sequenceOf(Ci(1))
    val si = setOf(5); val ss = setOf("s"); val ms = mutableSetOf(8); val ls = linkedSetOf(3, 1, 2); val se = setOf(E.A)
    println((b + si).toList()); println((a + ss).toList()); println((n + si).toList()); println((a + si).toList())
    val lm = b + ms; ms.add(9); println(lm.toList().sortedBy(::key))
    println((b + ls).toList()); println((a + ls).toList()); println((b + se).toList())
    val cs: Collection<Int> = listOf(4); println((b + cs).toList()); println((a + cs).toList())
    val ml = mutableListOf(1); val l1 = b + ml; val l2 = a + ml; val l3 = n + ml; ml.add(2)
    println(l1.toList()); println(l2.toList()); println(l3.toList())
    var mv = mutableListOf(1); val l4 = b + mv; val l5 = a + mv; mv.add(3); mv = mutableListOf(7); println(l4.toList()); println(l5.toList())
    println((b + mutableListOf(1, 2)).toList()); println((a + mutableListOf(1, 2)).toList())
    val mm = mapOf(1 to "o"); println((b + mm.keys).toList()); println((b + mm.values).toList()); println((a + mm.keys).toList()); println((a + mm.values).toList())
    println((b + Bag(2)).toList()); println((a + Bag(2)).toList())
    val it: Iterable<Int> = ml; println((b + it).toList())
    val ad = ArrayDeque(listOf(6)); val la = b + ad; ad.add(7); println(la.toList()); println((a + ad).toList())
    val ar = arrayOf(1, 2); val l6 = a + ar; val l7 = b + ar; ar[0] = 9; println(l6.toList()); println(l7.toList())
    val ars = arrayOf("p", "q"); println((a + ars).toList()); println((b + ars).toList())
    println((sh + arrayOf(Sq(1))).toList()); println((n + arrayOf(1)).toList()); println((n + arrayOf(1, null)).toList())
    println((a + arrayOf<Any>("z", 1)).toList())
    println((a + intArrayOf(1)).toList().size)
    println(vs("a", "b").toList()); println(va(1, 2).toList())
    val sqs = setOf(Sq(4)); println((sh + sqs).toList()); println((sequenceOf(Sq(1)) + setOf<Shape>(Ci(4))).toList())
   
    val lsq = listOf(Sq(4)); println((sh + lsq).toList()); val lsn = listOf(Sq(4), null); println((sh + lsn).toList().map { it == null })
    val ln = listOf(1, 2); println((n + ln).toList()); println((b + ln).toList()); val lnn = listOf(1, null); println((a + lnn).toList()); println((b + lnn).toList().map { it == null })
    println(gset(a, si).toList()); println(garr(a, ar).toList()); println(gml(a, ml).toList())
    println(iset(b, si).toList()); println(iset(a, ss).toList()); println(ilist(b, ln).toList()); println(ilist(a, ml).toList())
    val sets = listOf(si, setOf(6)); println(sets.fold(b) { acc, s -> acc + s }.toList())
    var acc: Sequence<Any> = a; acc += "p"; acc += si; acc += ss; acc += ln; acc += b; println(acc.toList())
    println((b + emptyList<Int>()).toList()); println((a + emptySequence()).toList())
    println((a + listOf(null)).toList()); println((a + sequenceOf(null)).toList()); println((a + arrayOf(null)).toList())
    println(b.toMutableList().let { it.addAll(a); it }); 
    println(sequence<Any> { yieldAll(a); yieldAll(ln); yieldAll(si) }.toList())
    println(sequenceOf(a, b).flatten().toList())
    println(a.zip(b).toList()); println(a.map { it as Any }.plus(1.5).toList())
}
