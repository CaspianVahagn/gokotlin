// P-668: type tests between types of the standard library in an inlined body, as on the JVM (the output is that of Kotlin 2.4.21). A test that is not decided is a diagnostic.
inline fun <T> list(x: T) = x is List<*>
inline fun <T> mlist(x: T) = x is MutableList<*>
inline fun <T> set(x: T) = x is Set<*>
inline fun <T> mset(x: T) = x is MutableSet<*>
inline fun <T> map(x: T) = x is Map<*, *>
inline fun <T> mmap(x: T) = x is MutableMap<*, *>
inline fun <T> coll(x: T) = x is Collection<*>
inline fun <T> mcoll(x: T) = x is MutableCollection<*>
inline fun <T> iter(x: T) = x is Iterable<*>
inline fun <T> miter(x: T) = x is MutableIterable<*>
inline fun <T> cs(x: T) = x is CharSequence
inline fun <T> cmp(x: T) = x is Comparable<*>
inline fun <T> num(x: T) = x is Number
inline fun <T> str(x: T) = x is String
inline fun <T> al(x: T) = x is ArrayList<*>
inline fun <T> hm(x: T) = x is HashMap<*, *>
inline fun <T> hs(x: T) = x is HashSet<*>

inline fun <T> ur(x: T): Boolean { return x is UIntRange || x is ULongRange }
inline fun <T> prog(x: T) = x is IntProgression
inline fun <T> rng(x: T) = x is IntRange
inline fun <reified R> Any.isA() = this is R
inline fun <reified R, T> isB(x: T) = x is R
inline fun <T> ints(x: T) = x is IntArray
interface Named
inline fun <T> named(x: T) = x is Named
interface I
open class O : I
class F : O()
@JvmInline value class V(val n: Int) : I
fun make(): ArrayDeque<Int> { println("make"); return ArrayDeque<Int>() }

fun main() {
    println("deque ${list(ArrayDeque(listOf(1)))} ${set(ArrayDeque<Int>())} ${mset(ArrayDeque<Int>())} ${map(ArrayDeque<Int>())} ${mmap(ArrayDeque<Int>())}")
    println("deque ${coll(ArrayDeque<Int>())} ${mcoll(ArrayDeque<Int>())} ${iter(ArrayDeque<Int>())} ${miter(ArrayDeque<Int>())} ${cs(ArrayDeque<Int>())} ${cmp(ArrayDeque<Int>())} ${num(ArrayDeque<Int>())} ${str(ArrayDeque<Int>())} ${hm(ArrayDeque<Int>())} ${hs(ArrayDeque<Int>())}")
    println("lmap ${list(LinkedHashMap<Int,Int>())} ${mlist(LinkedHashMap<Int,Int>())} ${set(LinkedHashMap<Int,Int>())} ${mset(LinkedHashMap<Int,Int>())} ${map(LinkedHashMap<Int,Int>())} ${mmap(LinkedHashMap<Int,Int>())}")
    println("lmap ${coll(LinkedHashMap<Int,Int>())} ${mcoll(LinkedHashMap<Int,Int>())} ${iter(LinkedHashMap<Int,Int>())} ${miter(LinkedHashMap<Int,Int>())} ${cs(LinkedHashMap<Int,Int>())} ${cmp(LinkedHashMap<Int,Int>())} ${num(LinkedHashMap<Int,Int>())} ${str(LinkedHashMap<Int,Int>())} ${al(LinkedHashMap<Int,Int>())} ${hm(LinkedHashMap<Int,Int>())} ${hs(LinkedHashMap<Int,Int>())}")
    println("lset ${list(LinkedHashSet<Int>())} ${mlist(LinkedHashSet<Int>())} ${set(LinkedHashSet<Int>())} ${mset(LinkedHashSet<Int>())} ${map(LinkedHashSet<Int>())} ${mmap(LinkedHashSet<Int>())}")
    println("lset ${coll(LinkedHashSet<Int>())} ${mcoll(LinkedHashSet<Int>())} ${iter(LinkedHashSet<Int>())} ${miter(LinkedHashSet<Int>())} ${cs(LinkedHashSet<Int>())} ${cmp(LinkedHashSet<Int>())} ${num(LinkedHashSet<Int>())} ${str(LinkedHashSet<Int>())} ${al(LinkedHashSet<Int>())} ${hm(LinkedHashSet<Int>())} ${hs(LinkedHashSet<Int>())}")
    println("sb ${list(StringBuilder())} ${mlist(StringBuilder())} ${set(StringBuilder())} ${mset(StringBuilder())} ${map(StringBuilder())} ${mmap(StringBuilder())}")
    println("sb ${coll(StringBuilder())} ${mcoll(StringBuilder())} ${iter(StringBuilder())} ${miter(StringBuilder())} ${cs(StringBuilder())} ${cmp(StringBuilder())} ${num(StringBuilder())} ${str(StringBuilder())} ${al(StringBuilder())} ${hm(StringBuilder())} ${hs(StringBuilder())}")
    println("range ${list(1..2)} ${set(1..2)} ${map(1..2)} ${coll(1..2)} ${iter(1..2)} ${miter(1..2)} ${cs(1..2)} ${cmp(1..2)} ${num(1..2)} ${str(1..2)}")
    println("lrange ${list(1L..2L)} ${set(1L..2L)} ${coll(1L..2L)} ${iter(1L..2L)} ${cmp(1L..2L)}")
    println("crange ${list('a'..'b')} ${set('a'..'b')} ${coll('a'..'b')} ${iter('a'..'b')} ${cmp('a'..'b')} ${cs('a'..'b')}")
    println("prog ${list(2 downTo 1)} ${set(2 downTo 1)} ${coll(2 downTo 1)} ${iter(2 downTo 1)} ${cmp(2 downTo 1)} ${num(1L..2L step 1)}")
    println("${iter(1u..2u)} ${coll(1u..2u)} ${iter(1uL..2uL)} ${coll(1uL..2uL)} ${ur(1u..2u)} ${iter('a'..'b' step 1)}")
    println("${prog(1..2)} ${prog(2 downTo 1)} ${rng(2 downTo 1)} ${rng(1..2)} ${prog(1L..2L)}")
    println("${named(ArrayDeque<Int>())} ${named(StringBuilder())} ${named(LinkedHashMap<Int, Int>())}")
    println("${StringBuilder().isA<CharSequence>()} ${ArrayDeque<Int>().isA<Set<Int>>()} ${LinkedHashSet<Int>().isA<Set<Int>>()}")
    if (list(make())) println("a list")
    // arrays keep the class of their elements
    println("${isB<Array<String>, Array<Int>>(arrayOf(1))} ${isB<Array<Int>, Array<Int>>(arrayOf(1))} ${isB<Array<Int>, Array<String>>(arrayOf("a"))} ${isB<Array<String>, Array<Int?>>(arrayOf<Int?>(1))}")
    println("${isB<Array<F>, Array<F>>(arrayOf(F()))} ${isB<Array<String>, Array<F>>(arrayOf(F()))} ${isB<Array<O>, Array<O>>(arrayOf<O>(F()))} ${isB<Array<Array<String>>, Array<Array<Int>>>(arrayOf(arrayOf(1)))} ${isB<Array<Array<Int>>, Array<Array<Int>>>(arrayOf(arrayOf(1)))}")
    println("${isB<Array<Int>, Array<V>>(arrayOf(V(1)))} ${isB<Array<V>, Array<V>>(arrayOf(V(1)))} ${ints(arrayOf(1))} ${ints(intArrayOf(1))} ${isB<Array<Int>, IntArray>(intArrayOf(1))}")
}
