// P-510 (ADR-0021, amendments): `A?` as the type argument of a supertype is a nested use of `A?`: every use has a nullable type argument, `Z<Int?>`; also through a supertype of a supertype, `by`, a base class and a generic function.
interface P<T> { fun next(): T; val v: T get() = next(); fun opt(): T? = null; fun put(x: T): Boolean = x == null }
interface Q<T> { fun next(): T? ; fun put(x: T?): String = "put $x" }
interface Mid<M> : P<M?>
interface Keep<K> : P<K>
class Z<A>(val xs: List<A>) : P<A?> { override fun next(): A? = xs.firstOrNull() }
class ZPut<A>(var last: A?) : P<A?> { override fun next(): A? = last; override val v: A? get() = last; override fun put(x: A?): Boolean { val had = last != null; last = x; return had } }
class M1<A>(val a: A) : Mid<A> { override fun next(): A? = null; override fun opt(): A? = a }
class K1<A>(val a: A) : Keep<A?> { override fun next(): A? = a; override fun opt(): A? = null }
class Y<B>(xs: List<B>) : P<B?> by Z(xs)
class Y2<B>(b: P<B?>) : P<B?> by b { override fun next(): B? = null }
class Lists<A>(val xs: List<A>) : P<List<A?>> { override fun next(): List<A?> = xs + null }
class Pairs<A>(val x: A) : P<Pair<A?, Int>> { override fun next(): Pair<A?, Int> = Pair(x, 1) }
class Funs<A>(val x: A) : P<(A?) -> A?> { override fun next(): (A?) -> A? = { it ?: x } }
abstract class Base<T>(val first: T) { abstract fun get(): T; open fun def(): T = first; fun both() = "$first ${get()} ${def()}" }
class Sub<A>(a: A) : Base<A?>(null) { val b: A = a; override fun get(): A? = b }
open class Sub2<A>(val a: A?) : Base<A?>(a) { override fun get(): A? = null; override fun def(): A? = super.def() }
class Sub3<C>(c: C) : Sub2<C>(c)
class QQ<A>(val a: A?) : Q<A?> { override fun next(): A? = a; override fun put(x: A?): String = super.put(x) + "!" }
class Two<A, B>(val a: A, val b: B) : P<A?> { override fun next(): A? = if (b == null) null else a }
data class D<A>(val a: A) : P<A?> { override fun next(): A? = a }
fun interface F<T> { fun f(x: T): T }
class FF<A> : F<A?> { override fun f(x: A?): A? = x }
fun <C> made(xs: List<C>): P<C?> = Z(xs)
fun <C> used(xs: List<C>): String { val z = Z(xs); val n = z.next(); return if (n == null) "none" else "some $n" }
fun <C> read(p: P<C>): C = p.next()
fun <T> firstOf(p: P<T?>): T? = p.next() ?: p.opt()
class Its<A>(val xs: List<A>) : Iterator<A?> { var i = 0; override fun hasNext() = i <= xs.size; override fun next(): A? = xs.getOrNull(i++) }
class Walk<A>(val xs: List<A>) : Iterable<A?> { override fun iterator(): Iterator<A?> = Its(xs) }
fun <A> ping(x: A, n: Int): String = if (n == 0) "${Z(listOf(x)).next()}" else pong(x, n - 1)
fun <A> pong(x: A, n: Int): String = if (n == 0) "pong" else ping(x, n - 1)
fun show(p: P<Int?>) = "${p.next()} ${p.v} ${p.opt()} ${p.put(null)} ${p.put(3)} ${p.next()?.plus(1)}"

fun main() {
    println(show(Z(listOf<Int?>(4)))); println(show(Z(listOf<Int?>()))); println(show(Z<Int?>(listOf(null))))
    val z: P<Int?> = Z(listOf<Int?>(4)); println(z.next()); println(z.next() == 4)
    val s: P<String?> = Z(listOf<String?>("a", null)); println(s.next()?.length); println(s.put(null)); println(s.put("x"))
    println(show(ZPut<Int?>(7))); println(show(M1<Int?>(8))); println(show(K1<Int?>(9))); println(show(Y(listOf<Int?>(5)))); println(show(Y2<Int?>(Z(listOf<Int?>(5)))))
    println(Lists(listOf<Int?>(1, 2)).next()); val l: P<List<String?>> = Lists(listOf<String?>("q")); println(l.next().size); println(l.next().last() == null)
    println(Pairs<Int?>(3).next()); val pp: P<Pair<String?, Int>> = Pairs<String?>("p"); println(pp.next().first?.length)
    println(Funs<Int?>(3).next()(null)); println(Funs<Int?>(3).next()(5))
    println(Sub<Int?>(1).both()); println(Sub2<Int?>(2).both()); println(Sub3<String?>("c").both()); val b: Base<Int?> = Sub<Int?>(6); println(b.get()?.plus(1)); println(b.first)
    println(QQ<Int?>(1).next()); println(QQ<Int?>(1).put(null)); println(QQ<String?>("s").put("t")); println(Two<Int?, String?>(1, null).next()); println(Two<Int?, Int>(1, 2).next())
    println(D<Int?>(1)); println(D<Int?>(1) == D<Int?>(1)); println(D<String?>(null).next()); println(D<Int?>(3).copy(a = null))
    println(FF<Int?>().f(1)); println(FF<Int?>().f(null)); val f: F<String?> = FF<String?>(); println(f.f("e")?.length)
    println(show(made(listOf<Int?>(11)))); println(used(listOf<Int?>(1))); println(used(listOf<Int?>())); println(used(listOf<String?>("w"))); println(used<Any?>(listOf(2)))
    println(read(Z(listOf<Int?>(12)))); println(firstOf<String?>(K1<String?>("k"))); println(firstOf<String?>(M1<String?>("m")))
    val o = object : P<Int?> { override fun next(): Int? = 21; override fun opt(): Int? = 22 }; println(show(o))
    val any: Any = Z(listOf<Int?>(1)); println(any is Z<*>)
    val ps = listOf<P<Int?>>(Z(listOf<Int?>(1)), M1<Int?>(2), o); println(ps.map { it.next() })
    for (x in Walk(listOf<Int?>(1, 2))) print("$x "); println(Walk(listOf<String?>("a")).toList()); println(ping<Int?>(1, 2)); println(pong<Int?>(1, 2)); println(ping<String?>(null, 0))
}
