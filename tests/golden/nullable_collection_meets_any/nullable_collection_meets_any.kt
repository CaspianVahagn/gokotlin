// P-854: null of a nullable list, set, map or array is null beside an `Any?` or a value of a type parameter, and the empty one is not
interface Shape

class Box(var a: Any?, var l: List<Int>?)

class Holder<T>(val t: T) {
    fun same(l: List<Int>?) = t == l
    fun sameAny(a: Any?) = a == t
    fun identical(a: Any?) = t === a
}

data class Two<A>(val a: A, val n: Int)

fun list(n: Int): List<Int>? = if (n == 0) null else if (n == 1) emptyList() else listOf(1, 2)
fun mutable(n: Int): MutableList<Int>? = if (n == 0) null else if (n == 1) mutableListOf() else mutableListOf(1, 2)
fun set(n: Int): Set<Int>? = if (n == 0) null else if (n == 1) emptySet() else setOf(1, 2)
fun map(n: Int): Map<String, Int>? = if (n == 0) null else if (n == 1) emptyMap() else mapOf("a" to 1)
fun ordered(n: Int): LinkedHashMap<String, Int>? = if (n == 0) null else if (n == 1) linkedMapOf() else linkedMapOf("a" to 1)
fun ints(n: Int): IntArray? = if (n == 0) null else intArrayOf(n)
fun shape(): Shape? = null

fun <T, U> identical(t: T, u: U) = t === u

inline fun same(x: Any?, y: Any?) = x == y

fun main() {
    val b = Box(null, null)
    println("${b.a == b.l} ${b.l == b.a} ${b.a != b.l}")
    b.a = listOf<Int>()
    println("${b.a == b.l} ${b.l == b.a} ${b.a != b.l}")

    val none: Any? = null
    println("array ${none == ints(0)} ${ints(0) == none} ${none == ints(1)}")
    println("interface ${shape() == list(0)} ${list(0) == shape()} ${shape() == list(1)}")
    for (i in 0..2) for (j in 0..2) {
        val a: Any? = list(i)
        val l = list(j)
        val s: Any? = set(i)
        val m: Any? = map(i)
        println("$i $j list ${a == l} ${l == a} ${a != l} ${a == mutable(j)} ${a?.equals(l)} ${same(a, l)}")
        println("$i $j set, map ${s == set(j)} ${set(j) != s} ${m == map(j)} ${map(j) != m} ${m == ordered(j)} ${ordered(i) == map(j)}")
        println("$i $j generic ${Holder(a).same(l)} ${Holder(l).sameAny(a)} ${Holder(l).t == a} ${Holder(l).identical(none)} ${identical(l, none)}")
        println("$i $j parts ${Pair(a, 1) == Pair(l, 1)} ${Two(l, 1) == Two(a, 1)} ${(l to 1).first == a} ${Triple(1, a, l).second == l}")
        println("$i $j lookup ${l in listOf(a)} ${listOf(5, a).indexOf(l)} ${listOf(l).any { it == a }} ${mapOf("k" to a)["k"] == l}")
        val branch = when (a) {
            l -> "equal"
            else -> "other"
        }
        val test = { x: Any? -> x == l }
        println("$i $j $branch ${test(a)}")
    }
}
