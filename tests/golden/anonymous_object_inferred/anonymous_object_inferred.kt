// P-580: the class of an anonymous object as the inferred type argument of an inlined call (`List(2) { object : P { ... } }`)
interface P { fun next(): Int }
interface G<T> { fun next(): T }
open class Base(val b: Int) { open fun f() = b }
fun objs(x: Int): List<P> = List(2) { i -> object : P { override fun next(): Int = x + i } }
fun mapped(xs: List<Int>): List<P> = xs.map { object : P { override fun next(): Int = it * 2 } }
fun letted(x: Int): P = x.let { object : P { override fun next(): Int = it + 1 } }
fun member(): Int { val xs = List(3) { i -> object { val sq = i * i; fun twice() = sq * 2 } }; return xs.sumOf { it.sq + it.twice() } }
fun member2(xs: List<String>): String { val ys = xs.map { s -> object { val len = s.length
 override fun toString() = "$s:$len" } }; return ys.joinToString { it.toString() + it.len } }
fun two(x: Int): List<P> { val a = List(1) { i -> object : P { override fun next(): Int = x + i } }; val b = List(2) { i -> object : P { override fun next(): Int = x * i } }; return a + b }
fun <T> gen(xs: List<T>): List<G<T>> = xs.map { x -> object : G<T> { override fun next(): T = x } }
fun <T, R> gen2(xs: List<T>, f: (T) -> R): List<G<R>> { val ys = xs.map { x -> object : G<R> { val y = f(x)
 override fun next(): R = y } }; return ys.filter { it.y != null }.map<Any, G<R>> { it as G<R> } }
fun shared(): Int { var n = 0; val ps = List(3) { object : P { override fun next(): Int { n++
 return n } } }; ps.forEach { it.next() }; val r = n; return r + ps[0].next() }
fun shared2(xs: List<Int>): Int { var n = 0; val ps = xs.map { x -> object : P { override fun next(): Int { n += x; return n } } }; return ps.sumOf { it.next() } }
fun sub(x: Int): List<Base> = List(2) { i -> object : Base(x + i) { override fun f() = super.f() * 10 } }
fun nested(xs: List<Int>): List<List<P>> = xs.map { a -> xs.map { b -> object : P { override fun next(): Int = a * b } } }
fun cond(x: Int): P? = x.takeIf { it > 1 }?.let { object : P { override fun next(): Int = it } }
inline fun <T> both(f: (Int) -> T): List<T> = listOf(f(1), f(2))
fun twoCopies(x: Int): List<P> = both { i -> object : P { override fun next(): Int = x + i } }
fun twoCopies2(x: Int): Int { val a = both { i -> object { val v = x + i } }; val b = both { i -> object { val v = x * i } }; return a.sumOf { it.v } + b.sumOf { it.v } }
private inline fun mk(x: Int) = object : P { val y = x
 override fun next() = y + x }
fun useMk(): Int = mk(3).next() + mk(4).next()
private inline fun <T> mkg(x: T) = object : G<T> { val y = x
 override fun next(): T = y }
fun useMkg(): String = "" + mkg(3).next() + mkg("s").next()
class Holder(val k: Int) {
    private val secret = 7
    fun ps(n: Int): List<P> = List(n) { i -> object : P { override fun next(): Int = k + i + secret + own() } }
    private fun own() = 100
    val lazyOnes = List(2) { object : P { override fun next(): Int = it } }
}
open class OHolder(val k: Int) {
    private val secret = 7
    private var cnt = 0
    open fun name() = 1
    fun ps(n: Int): List<P> = List(n) { i -> object : P { override fun next(): Int { cnt += 1; return k + i + secret + name() + cnt } } }
}
class OSub : OHolder(5) { override fun name() = 1000 }
class GH<A>(val a: A) { fun ps(n: Int): List<G<Pair<A, Int>>> = List(n) { i -> object : G<Pair<A, Int>> { override fun next() = a to i } } }
fun Int.ext(): List<P> = List(2) { i -> object : P { override fun next(): Int = this@ext + i } }
fun deep(x: Int): List<P> = List(2) { i -> object : P { val inner = object : P { override fun next(): Int = x * 100 + i }
 override fun next(): Int = inner.next() } }
fun withLocal(x: Int): List<P> { fun h(k: Int): Int { return k * x }
 return List(2) { i -> object : P { override fun next(): Int = h(i + 1) } } }
fun runs(x: Int): Int { val o = run { val q = x + 1; object { val w = q; fun a() = w * q } }; return o.w + o.a() }
fun lam(x: Int): Int { val f = { y: Int -> List(2) { i -> object : P { override fun next(): Int = x + y + i } } }; return f(1).sumOf { it.next() } + f(2).sumOf { it.next() } }
val top = List(2) { i -> object : P { override fun next(): Int = i + 40 } }
fun smart(x: Any): List<P> = if (x is String) List(1) { object : P { override fun next(): Int = x.length } } else listOf()
fun nul(x: String?): List<P> = if (x != null) List(1) { object : P { override fun next(): Int = x.length } } else List(1) { object : P { override fun next(): Int = -1 } }
fun <T> optT(x: T?): List<G<T?>> = List(1) { object : G<T?> { override fun next(): T? = x } }
inline fun <reified T> reif(xs: List<Any>): List<G<Boolean>> = xs.map { x -> object : G<Boolean> { override fun next() = x is T } }
fun deep2(x: Int): Int { val os = List(2) { i -> object { val ps = List(2) { j -> object { val s = x + i * 10 + j * 100 } } } }; return os.sumOf { o -> o.ps.sumOf { it.s } } }
inline fun <T> twice(f: () -> T): List<T> { val a = f(); return listOf(a, f()) }
class Reg(private val base: Int) { private var hits = 0
    fun all(): List<P> = twice { object : P { override fun next(): Int { hits++
        return base + hits } } }
    fun own(): Int = twice { object { val k = base + hits } }.sumOf { it.k } }
interface Two { fun a() = 1 }
fun twoSuper(): Int = List(2) { i -> object : P, Two { override fun next() = i } }.sumOf { it.next() + it.a() }
fun str(): String = List(1) { object : P { override fun next() = 1
    override fun toString() = "me" } }.joinToString { "$it" }
fun main() {
    println("${deep2(1)} ${Reg(3).all().map { it.next() }} ${Reg(3).own()} ${twoSuper()} ${str()}")
    println(objs(10).map { it.next() }); println(mapped(listOf(1, 2)).map { it.next() }); println(letted(4).next())
    println(member()); println(member2(listOf("a", "bcd"))); println(two(3).map { it.next() })
    println(gen(listOf("x", "y")).map { it.next() }); println(gen(listOf<Int?>(1, null)).map { it.next() }); println(gen2(listOf(1, 2)) { "<$it>" }.map { it.next() })
    println(shared()); println(shared2(listOf(1, 2, 3))); println(sub(1).map { it.f() }); println(nested(listOf(2, 3)).map { l -> l.map { it.next() } })
    println("${cond(1)?.next()} ${cond(5)?.next()}")
    println(twoCopies(5).map { it.next() }); println(twoCopies2(5)); println(useMk()); println(useMkg())
    println(Holder(1).ps(2).map { it.next() }); println(Holder(1).lazyOnes.map { it.next() }); println(OSub().ps(2).map { it.next() }); println(GH("g").ps(2).map { it.next() })
    println(9.ext().map { it.next() }); println(deep(2).map { it.next() }); println(withLocal(3).map { it.next() }); println(runs(2)); println(lam(1))
    println(top.map { it.next() }); println(smart("abc").map { it.next() }); println(nul("ab").map { it.next() } + nul(null).map { it.next() })
    println(optT<Int?>(null).map { it.next() } + optT<String?>("s").map { it.next() })
    println(reif<Int>(listOf(1, "a")).map { it.next() }); println(reif<String>(listOf(1, "a")).map { it.next() })
}
