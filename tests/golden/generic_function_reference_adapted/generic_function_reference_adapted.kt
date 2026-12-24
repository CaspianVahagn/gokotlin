// P-462: a reference to a generic function with a `T?`, a pair or a nullable value class in its signature is an adapter; the output is JVM Kotlin's.
fun <T> mk(): T? = null
fun <T> tk(t: T?): Int = if (t == null) 0 else 1
fun <T : Any> tk2(t: T?): T? = t
fun ap(f: (Int?) -> Int) = f(null)
class P(val n: Int)
fun main() {
    val a: (Int?) -> Int = ::tk
    println(a(1))
    println(a(null))
    println(ap(::tk))
    val b: (Int?) -> Int? = ::tk2
    println(b(1))
    println(b(null))
    val bp: (P?) -> P? = ::tk2
    println(bp(P(3))!!.n)
    println(bp(null) == null)
    val bs: (String?) -> String? = ::tk2
    println(bs("x"))
    val ba: (Any?) -> Any? = ::tk2
    println(ba("x"))
    println(ba(null))
    val c: () -> Int? = ::mk
    println(c())
    val cs: () -> String? = ::mk
    println(cs())
    val cp: () -> P? = ::mk
    println(cp() == null)
    println(listOf(1, null).map(::tk))
    val l: (List<Int>?) -> List<Int>? = ::tk2
    println(l(listOf(1)))
    println(l(null))
    pairs()
}
fun <T> two(t: T): Pair<T, T> = Pair(t, t)
data class Seg(val a: Int)
@JvmInline value class V(val a: Int)
fun <T> tw(t: T, s: Seg?): Int = if (s == null) 0 else 1
fun <T> o(t: T): V? = V(1)
fun pairs() {
    val f: (Int) -> Pair<Int, Int> = ::two
    println(f(1))
    println(listOf(1, 2).map(::two))
    val g: (Int, Seg?) -> Int = ::tw
    println(g(1, null))
    val h: (Int) -> V? = ::o
    println(h(1))
    println(listOf(1).map(::o))
}
