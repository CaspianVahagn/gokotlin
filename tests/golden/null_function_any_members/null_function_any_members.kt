// P-462: a null function value in properties, lazy values, arrays, aliases, suspend and extension function types; the output is JVM Kotlin's.
typealias Cb = (() -> Unit)?
typealias Handler = (String) -> Int
fun none(): (() -> Unit)? = null
fun some(): (() -> Unit)? = {}
val top: Any? by lazy { none() }
val top2 by lazy<Any?> { none() }
val topVal: Any? = none()
var topVar: Any? = some()
class C(n: (() -> Unit)?) {
    val m: Any? by lazy { n }
    var d: Any? = n
    val e: Any? = n
    val g: Any? get() = none()
    var s: Any? = 1
        set(v) { field = v }
    companion object { val k: Any? = none() }
}
open class Base(open val p: Any?)
class Sub(n: (() -> Unit)?) : Base(n)
class Ov(p: (() -> Unit)?) : Base(p)
interface I { val q: Any?; fun h(): Any? }
class Im(override val q: Any?) : I { override fun h(): Any? = q }
abstract class G<T>(val t: T) { fun any(): Any? = t; open fun x(o: Any?) = o == null }
class GF(f: (() -> Unit)?) : G<(() -> Unit)?>(f)
fun String.recv(f: (String.() -> Int)?): Any? = f
fun main() {
    val n = none()
    val f = some()
    println("${top == null} ${top2 == null} ${topVal == null} ${topVar == null}")
    topVar = n
    println(topVar == null)
    val c = C(n)
    println("${c.m == null} ${c.d == null} ${c.e == null} ${c.g == null} ${C.k == null}")
    c.d = f
    println(c.d == null)
    c.d = n
    println(c.d == null)
    c.s = n
    println(c.s == null)
    println(Sub(n).p == null)
    println(Ov(n).p == null)
    println((Ov(n) as Base).p == null)
    val i: I = Im(n)
    println("${i.q == null} ${i.h() == null}")
    println("${GF(n).any() == null} ${GF(n).x(GF(n).t)}")
    val cb: Cb = null
    val a: Any? = cb
    println(a == null)
    val h: Handler? = null
    val b: Any? = h
    println(b == null)
    val r: (String.() -> Int)? = null
    val rr: Any? = r
    println(rr == null)
    println("x".recv(r) == null)
    val sus: (suspend () -> Unit)? = null
    val ss: Any? = sus
    println(ss == null)
    println("$sus")
    val sus2: (suspend (Int) -> Int)? = { it }
    val s2: Any? = sus2
    println(s2 == null)
    val arr = arrayOf<Any?>(n, f)
    println(arr.map { it == null })
    arr[1] = n
    println(arr[1] == null)
    val arr2 = Array<Any?>(2) { n }
    println(arr2[0] == null)
    val nulls = arrayOfNulls<Any?>(2); nulls[0] = n
    println(nulls[0] == null)
    val ls = List<Any?>(2) { n }
    println(ls[0] == null)
    val ml = MutableList<Any?>(2) { n }
    println(ml[0] == null)
    val bl = buildList<Any?> { add(n); add(f); addAll(listOf(n, f)) }
    println(bl.map { it == null })
    val fs = listOf(n, f)
    println(fs.map<(() -> Unit)?, Any?> { it }.map { it == null })
    println(fs.toList<Any?>().map { it == null })
    println(fs.fold<(() -> Unit)?, Any?>(1) { _, x -> x } == null)
    println(fs.associate { "k" to it }.mapValues<String, (() -> Unit)?, Any?> { it.value }["k"] == null)
    println(fs.firstOrNull() == null)
    println(fs.filterNotNull().size)
    println(fs.mapNotNull { it }.size)
    val ff: Any? = fs.first()
    println(ff == null)
    val (x, y) = Pair<Any?, Any?>(n, f)
    println("${x == null} ${y == null}")
    val t: Triple<Any?, Int, Any?> = Triple(n, 1, f)
    println("${t.first == null} ${t.third == null}")
    val p0 = Pair(n, 1)
    val p1: Pair<Any?, Any?> = p0
    println("${p1.first == null}")
    println(p0)
    println(p1)
    val gen: () -> (() -> Unit)? = { n }
    val ga: () -> Any? = gen
    println(ga() == null)
    val take: (Any?) -> Boolean = { it == null }
    println(take(n))
    val tk: ((() -> Unit)?) -> Boolean = take
    println(tk(n))
    println(runCatching<Any?> { n }.getOrNull() == null)
    println(runCatching { n }.isSuccess)
    println(runCatching { n }.getOrDefault(f) == null)
    val rc: Any? = run { n }
    println(rc == null)
    val wh: Any? = with(1) { n }
    println(wh == null)
    val lb: Any? = listOf(1).let { if (it.size == 1) n else 2 }
    println(lb == null)
    val sc: Any? = "a".takeIf { false } ?: n
    println(sc == null)
    val tr: Any? = try { n } finally { }
    println(tr == null)
    println(arrayOf(n, f).any { it == null })
    println(setOf(1).map<Int, Any?> { n }.count { it == null })
    
    println(runCatching { requireNotNull(n as Any?) }.isFailure)
    println(runCatching { checkNotNull(n) }.isFailure)
}
