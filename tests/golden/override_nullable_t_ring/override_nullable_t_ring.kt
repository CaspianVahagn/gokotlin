// P-487: two interfaces with a `T?` in one, delegation, `super`, object expressions, references, enum and value class arguments, NaN and -0.0.
interface Source<T> { fun next(): T?; val peek: T? }
interface Sink<T> { fun put(x: T?): Boolean; var last: T? }
interface Both<T> : Source<T>, Sink<T>

class Ring(private val xs: List<Int>) : Both<Int> {
    private var i = 0
    override var last: Int? = null
        set(v) { println("set $v"); field = v?.plus(1) }
    override val peek: Int? get() = xs.getOrNull(i)
    override fun next(): Int? { val v = peek ?: return null; i++; return v }
    override fun put(x: Int?): Boolean { last = x; return x != null && x > 1 }
}

open class Words : Source<String> {
    var n = 0
    override val peek: String? = "p"
    override fun next(): String? = when (n++) { 0 -> "a"; 1 -> ""; else -> null }
}
class Loud : Words() {
    override fun next(): String? = super.next()?.let { it.uppercase() + "!" }
    override val peek: String? get() = if (n > 1) null else super.peek
}

@JvmInline value class Id(val v: Int)
data class P(val x: Int, val y: Double?)
enum class E { A, B }

class Fn(val f: (Int) -> String?) : Source<String> {
    var c = 0
    override fun next(): String? = f(c++)
    override val peek: String? get() = f(c)
}
class Ids : Source<Id> { var c = 0; override fun next(): Id? = if (c++ < 2) Id(c) else null; override val peek: Id? get() = Id(-c) }
class Ps : Source<P> { override fun next(): P? = P(1, null); override val peek: P? = null }
class Es(var e: E?) : Source<E> { override fun next(): E? = e.also { e = null }; override val peek: E? get() = e }
class Lists : Source<List<Int>> { override fun next(): List<Int>? = null; override val peek: List<Int>? = listOf(1, 2) }
class Dbl : Source<Double> { override fun next(): Double? = Double.NaN; override val peek: Double? = -0.0 }

fun <T> drain(s: Source<T>): List<T> { val out = mutableListOf<T>(); while (true) { out += s.next() ?: break }; return out }
fun <T> eq(s: Source<T>, x: T?): Boolean = s.peek == x
fun fill(s: Sink<Int>, vararg xs: Int?): Int = xs.count { s.put(it) }
fun trace(s: String, v: Int?): Int? { println("arg $s"); return v }

class Holder<S : Source<Int>>(val s: S) { fun sum(): Int { var t = 0; while (true) { val x = s.next() ?: return t; t += x } } }
class Deleg(s: Both<Int>) : Both<Int> by s { override fun next(): Int? = null }

fun main() {
    val r = Ring(listOf(1, 2, 3))
    println(drain(r)); println(r.next()); println(r.peek == null)
    println(fill(r, 1, null, 5)); println(r.last)
    val sk: Sink<Int> = r
    sk.last = null; println(sk.last); sk.last = 9; println("${sk.last} ${sk.last!! + 1}")
    r.last = r.last?.times(2); println(r.last)
    println(drain(Words())); println(drain(Loud()))
    val l: Source<String> = Loud(); println("${l.peek} ${l.next()} ${l.next()} ${l.peek}")
    println(drain(Ids())); println(Ids().next()?.v); println(eq(Ids(), Id(0)))
    println(Ps().next()); val ps: Source<P> = Ps(); println(ps.next() == P(1, null)); println(ps.next()?.y ?: "none")
    println(drain(Es(E.B))); val es: Source<E> = Es(E.A)
    when (es.next()) { E.A -> println("is A"); E.B -> println("is B"); null -> println("nul") }
    when (es.next()) { E.A -> println("is A"); E.B -> println("is B"); null -> println("nul") }
    println(Lists().peek?.size); println(eq(Lists(), listOf(1, 2))); println((Lists() as Source<List<Int>>).next()?.size)
    println(Dbl().next() == Double.NaN); println(eq(Dbl(), 0.0)); println(eq(Dbl(), -0.0)); println(Dbl().peek)
    println(drain(Fn { if (it < 3) "f$it" else null })); println(Holder(Ring(listOf(4, 5))).sum())
    val d = Deleg(Ring(listOf(7))); println("${d.next()} ${d.peek} ${d.put(3)} ${d.last}")
    val o = object : Source<Int> { override fun next(): Int? = trace("n", 4); override val peek: Int? get() = try { "x".toInt() } catch (e: Exception) { null } finally { println("fin") } }
    println(o.next()!! + (o.next() ?: 0)); println(o.peek); val os: Source<Int> = o; println(os.peek ?: -1)
    val f: () -> Int? = o::next; println(f()); val g = Ring::next; println(g(Ring(listOf(8))))
    val any: Any = Ring(listOf(6)); if (any is Ring) println(any.next())
    val xs = listOf<Source<Int>>(Ring(listOf(1)), Ring(emptyList())); println(xs.map { it.next() }); println(xs.mapNotNull { it.peek })
    println(listOf(Ring(listOf(3)), Ring(listOf(2))).sortedBy { it.next() ?: 0 }.map { it.peek })
    println(mapOf(1 to Ring(listOf(3)))[1]?.next())
    val s: Any? = Ring(listOf(11)).next(); println(s == 11); println(Ring(listOf()).next().toString() + "|" + r.next().hashCode())
}
