// P-581: the default of a parameter is an anonymous object that reads a parameter, an earlier default, `this` or a type parameter of the declaration
interface P<T> { fun next(): T }
fun <T> run1(x: T, p: P<T> = object : P<T> { override fun next(): T = x }): T = p.next()
fun plain(x: Int, y: Int = x + 1, p: P<Int> = object : P<Int> { override fun next(): Int = x * 100 + y }): Int = p.next()
fun noCap(p: P<Int> = object : P<Int> { override fun next(): Int = 5 }): Int = p.next()
class Box<A>(val a: A, private val n: Int) {
    private val secret = 9
    fun get(k: Int = 1, p: P<Pair<A, Int>> = object : P<Pair<A, Int>> { override fun next() = Pair(a, n + k + secret) }): Pair<A, Int> = p.next()
    fun <B> two(b: B, p: P<Pair<A, B>> = object : P<Pair<A, B>> { override fun next() = Pair(a, b) }) = p.next()
}
class K(val x: Int, val p: P<Int> = object : P<Int> { override fun next(): Int = x * 2 })
class KG<T>(x: T, val p: P<T> = object : P<T> { override fun next(): T = x })
data class Dc(val x: Int, val p: P<Int> = object : P<Int> { override fun next(): Int = x + 1000 })
open class Op(val v: Int) {
    private val hid = 3
    private var cnt = 0
    open fun name() = "op"
    fun f(p: P<String> = object : P<String> { override fun next(): String { cnt += 1
        return name() + v + hid + cnt } }): String = p.next()
}
class OpS : Op(4) { override fun name() = "ops" }
fun Int.ext(p: P<Int> = object : P<Int> { override fun next(): Int = this@ext * 3 }): Int = p.next()
interface I { val z: Int; fun g(m: Int, p: P<Int> = object : P<Int> { override fun next(): Int = m + z }): Int }
class IImpl(override val z: Int) : I { override fun g(m: Int, p: P<Int>): Int = p.next() * 10 }
fun lam(x: Int, f: () -> P<Int> = { object : P<Int> { override fun next(): Int = x + 7 } }): Int = f().next()
fun letd(x: Int, p: P<Int> = (x * 2).let { y -> object : P<Int> { override fun next(): Int = y + x } }): Int = p.next()
fun nest(x: Int, p: P<P<Int>> = object : P<P<Int>> { override fun next(): P<Int> = object : P<Int> { override fun next(): Int = x + 1 } }): Int = p.next().next()
open class Base(val q: Int)
fun sup(x: Int, b: Base = object : Base(x * 5) { }): Int = b.q
fun va(vararg xs: Int, p: P<Int> = object : P<Int> { override fun next(): Int = xs.sum() }): Int = p.next()
inline fun inl(x: Int, p: P<Int> = object : P<Int> { override fun next(): Int = x - 1 }): Int = p.next()
fun lst(xs: List<Int>, ps: List<P<Int>> = xs.map { object : P<Int> { override fun next(): Int = it + xs.size } }): Int = ps.sumOf { it.next() }
fun lst2(n: Int, ps: Int = List(n) { i -> object { val s = i + n } }.sumOf { it.s }): Int = ps
fun <T> opt(x: T?, p: P<String> = object : P<String> { override fun next(): String = "o" + x }): String = p.next()
fun side(x: Int, y: Int = x, p: P<Int> = object : P<Int> { val s = y
    override fun next(): Int = s + x }): Int = p.next()
private fun priv(x: Int, p: P<Int> = object : P<Int> { override fun next(): Int = x }) = p.next()
var log = ""
fun eff(s: String): Int { log += s; return s.length }
fun ord(a: Int, p: P<Int> = object : P<Int> { val e = eff("d")
    override fun next(): Int = a + e }, c: Int): Int = p.next() + c
enum class En(val x: Int, val p: P<Int> = object : P<Int> { override fun next(): Int = x + 1 }) { A(1), B(5) }
object Ob { val w = 8; fun f(x: Int, p: P<Int> = object : P<Int> { override fun next(): Int = x + w }) = p.next() }
class Sub(k: Int) : Sp(k)
open class Sp(val k: Int, val p: P<Int> = object : P<Int> { override fun next(): Int = k * 7 })
fun outer(k: Int): Int { val m = k + 1; fun inner(x: Int, p: P<Int> = object : P<Int> { override fun next(): Int = x * 10 + m }): Int = p.next()
    return inner(2) + run { inner(k) } }
fun main() {
    println("${run1(3)} ${run1("s")} ${run1<Int?>(null)} ${plain(1)} ${plain(1, 5)} ${noCap()} ${plain(2, p = object : P<Int> { override fun next() = -1 })}")
    val b = Box("a", 1); println("${b.get()} ${b.get(5)} ${b.two(2.5)} ${Box(1, 2).two("z")}")
    println("${K(4).p.next()} ${KG("kg").p.next()} ${KG(1).p.next()} ${Dc(1).p.next()} ${Dc(1).copy(x = 2).p.next()}")
    val o = OpS(); println("${o.f()} ${o.f()} ${Op(1).f()} ${6.ext()} ${IImpl(3).g(4)} ${(IImpl(3) as I).g(5)}")
    println("${lam(1)} ${letd(2)} ${nest(3)} ${sup(2)} ${va(1, 2, 3)} ${va()} ${inl(3)} ${lst(listOf(1, 2))} ${lst2(3)} ${opt(1)} ${opt<String>(null)} ${side(2)} ${priv(3)}")
    println("${ord(eff("aa"), c = eff("ccc"))} $log"); println("${En.B.p.next()} ${En.A.p.next()} ${Ob.f(1)} ${Sub(3).p.next()} ${outer(4)}")
    val q = run1(1); var w = 5; val f = { run1(w) }; w = 6; println("$q ${f()}"); println(listOf(1, 2).map { plain(it) })
}
