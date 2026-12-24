// P-462: a null function value is null wherever it becomes an Any? (classes, generics, collections, lambdas, casts, results); the output is JVM Kotlin's.
fun none(): (() -> Unit)? = null
fun some(): (() -> Unit)? = {}
class Ex(val payload: Any?) : Exception("ex")
data class Da(val a: Any?, val b: Int = 0)
class Late { lateinit var s: Any; var x: Any? = 0 }
inline fun <reified T> isT(a: Any?) = a is T
inline fun <reified T> ofT(a: T): Any? = a
inline fun inl(a: Any?, f: (Any?) -> Boolean) = f(a)
class Bx<T>(var t: T) { fun put(x: T): Any? { t = x; return t }; fun same(o: Any?) = o == t; fun nul(): Boolean = t == null; fun opt(): T? = t }
fun <T> opt(t: T?): Any? = t
fun <T> optn(t: T?) = t == null
fun <T> store(m: MutableList<T>, t: T) { m.add(t) }
fun <T : Any> nn(t: T?): Any? = t ?: "dflt"
fun Any?.isN() = this == null
interface Sink { fun put(a: Any?): Boolean }
class S1 : Sink { override fun put(a: Any?) = a == null }
fun interface Fi { fun f(a: Any?): Boolean }
open class Sup(val a: Any?) { constructor(f: (() -> Unit)?, i: Int) : this(f) }
class SubB(f: (() -> Unit)?) : Sup(f, 1)
enum class En(val a: Any?) { A(none()), B(some()) }
fun rec(n: (() -> Unit)?, d: Int): Any? = if (d == 0) n else rec(n, d - 1)
tailrec fun tr(n: Any?, d: Int): Any? = if (d == 0) n else tr(none(), d - 1)
fun dfl(a: Any? = none()) = a == null
fun main() {
    val n = none()
    val f = some()
    try { throw Ex(n) } catch (e: Ex) { println(e.payload == null) }
    println(Da(n).a == null)
    println(Da(n))
    println(Da(n) == Da(null))
    println(Da(n).hashCode() == Da(null).hashCode())
    println(Da(1).copy(a = n).a == null)
    val l = Late()
    l.x = n
    println(l.x == null)
    println(isT<Any>(n))
    println(isT<Any>(f))
    println(isT<Any?>(n))
    println(ofT(n) == null)
    println(ofT(f) == null)
    println(inl(n) { it == null })
    println(n.isN())
    println(f.isN())
    val b = Bx<Any?>(f)
    b.t = n
    println(b.nul())
    println(b.put(n) == null)
    println(b.same(n))
    println(b.opt() == null)
    val b2 = Bx(n)
    println(b2.nul())
    println(b2.same(null))
    println(b2.same(f))
    println(b2.put(f) == null)
    println(b2.opt() == null)
    val b3: Bx<*> = Bx(n)
    println(b3.t == null);
    val b4: Bx<out Any?> = Bx(n)
    println(b4.t == null)
    println(opt(n) == null)
    println(optn(n))
    println(optn(f))
    println(nn(n))
    println(nn(f) == null)
    val sm = mutableListOf<Any?>()
    store(sm, n)
    println(sm[0] == null)
    println(S1().put(n))
    println(S1().put(f))
    val s: Sink = S1()
    println(s.put(n))
    val fi = Fi { it == null }
    println(fi.f(n))
    println(SubB(n).a == null)
    println(Sup(n, 1).a == null)
    println(En.A.a == null)
    println(En.B.a == null)
    println(rec(n, 2) == null)
    println(tr(1, 2) == null)
    println(dfl())
    println(dfl(f))
    val m = mutableMapOf<String, Any?>("a" to n)
    m["b"] = n
    m.put("d", n)
    println(m.values.map { it == null })
    println(m.getOrDefault("a", 1) == null)
    println(m.getOrPut("z") { n } == null)
    println(m.getOrDefault("q", n) == null)
    println(m)
    println(m.containsValue(n))
    println(m.toList().map { it.second == null })
    println(m.mapValues { n }.values.all { it == null })
    val xs = mutableListOf<Any?>(1, "a", null)
    println(xs.contains(n))
    println(xs.indexOf(n))
    println(xs.remove(n))
    println(xs.size)
    println((xs + n)[2] == null)
    println((listOf<Any?>(1) + listOf(n))[1] == null)
    println(xs.contains(f))
    xs += n
    println(xs.last() == null)
    println(xs.getOrNull(2) == null)
    for (i in xs.indices) xs[i] = n
    println(xs.all { it == null })
    val ar = arrayOfNulls<Any>(2)
    ar.fill(n)
    println(ar.all { it == null })
    println(ar.contains(n))
    println(listOf<Any?>(n) == listOf<Any?>(null))
    println(listOf(n, null).hashCode() == listOf<Any?>(null, null).hashCode())
    println(listOf(1, 2).associateWith<Int, Any?> { n })
    println(listOf(1).zip(listOf(n)).first().second == null)
    println(listOf(1).zip(listOf<Any?>(n)))
    var acc: Any? = 1; listOf(n, f).forEach { acc = it }
    println(acc == null)
    for (x in listOf(n)) acc = x
    println(acc == null)
    val (p, q) = n to f
    acc = p
    println(acc == null)
    acc = q
    println(acc == null)
    val df: () -> Any? = ::none
    println(df() == null)
    val lam: () -> Any? = { none() }
    println(lam() == null)
    val sel = if (f != null) n else f
    val any: Any? = sel
    println(any == null)
    val o = object { val v: Any? = n; fun g(): Any? = n }
    println("${o.v == null} ${o.g() == null}")
    println(listOf<Any?>(n).joinToString())
    println(listOf(n))
    println(setOf("a").map { n })
    println(mapOf("k" to n))
    println(Triple(n, 1, n))
    println(arrayOf(n).contentToString())
    println(buildString { append(n as Any?); append("$n") })
    when (val x: Any? = n) { is String -> println("s"); null -> println("nul"); else -> println("else") }
    when (n) { null -> println("nul"); else -> println("else") }
    println(n?.let { 1 } ?: 2)
    println((n ?: f) == null)
    val z: Any = n ?: f ?: 3
    println(z == 3)
    println(n == null)
    println(a(n, f))
    println(runCatching<Any?> { n }.getOrThrow() == null)
    println(runCatching<Any?> { n })
    println(runCatching { n }.map { it == null })
}
fun a(x: Any?, y: Any?): Boolean = x == y
