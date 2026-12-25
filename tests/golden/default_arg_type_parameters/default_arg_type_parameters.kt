// P-551: a default argument that names the type parameters of its declaration gets the type arguments of the call
interface P<T> { fun next(): T }
class Z<A>(val xs: List<A>) : P<A> { override fun next(): A = xs.first() }
class Y<B>(xs: List<B>, val z: P<B> = Z(xs)) { fun n(): B = z.next() }
class Sec<T>(val xs: List<T>) { constructor(x: T, z: P<T> = Z(listOf(x))) : this(listOf(z.next())) }
open class Base<T>(xs: List<T>, val z: P<T> = Z(xs))
class Der<X>(x: X) : Base<X>(listOf(x))
class Texts(x: String) : Base<String>(listOf(x))
data class D<T>(val a: T, val zs: P<T> = Z(listOf(a)), val more: List<P<T>> = listOf(zs))
class Box<T>(val v: T) {
    fun wrap(xs: List<T> = listOf(v), z: P<T> = Z(xs)): T = z.next()
    fun <R> both(r: R, p: Pair<T, List<R>> = Pair(v, listOf(r)), z: P<P<R>> = Z(listOf(Z(p.second)))): String = "${p.first} ${z.next().next()}"
}
class Last<T>(var last: T? = null) { fun put(x: T, was: T? = last): T? { last = x; return was } }

fun <B> yy(xs: List<B>, z: P<B> = Z(xs)): B = z.next()
fun <T> Box<T>.ext(z: P<T> = Z(listOf(v))): T = z.next()
fun <T> single(x: T): List<T> = listOf(x)
fun <T> nested(x: T, xs: List<T> = single(x), ys: List<List<T>> = single(xs)): String = "$xs $ys"
fun <T> size(xs: List<T> = emptyList()): Int = xs.size
fun <T> lam(x: T, f: (T) -> List<T> = { listOf(it, it) }): List<T> = f(x)
fun <T> put(x: T, l: Last<T> = Last(), m: Last<T> = Last(x)): String { l.put(x); return "${l.last} ${m.last}" }
fun <T> rec(xs: List<T>, n: Int, z: P<T> = Z(xs)): T = if (n == 0) z.next() else rec(xs, n - 1)
fun <T> log(x: T): T { println("log $x"); return x }
fun <T> order(a: T, b: P<T> = Z(listOf(log(a))), c: T = b.next(), d: T): String = "$a ${b.next()} $c $d"
fun <T> inside(t: T): T = yy(listOf(t))

// Q581: a call through an override or an inherited member takes the default of the declaration that has it
interface Shape<T> { val t: T; fun f(z: P<T> = Z(listOf(t)), n: Int = 1): T }
class Sq(override val t: Int) : Shape<Int> { override fun f(z: P<Int>, n: Int): Int = z.next() + n }
open class Op<T>(val t: T) { open fun f(z: P<T> = Z(listOf(t))): String = "op ${z.next()}" }
class Inherits<E>(e: E) : Op<List<E>>(listOf(e))
class Overrides<E>(e: E) : Op<List<E>>(listOf(e)) { override fun f(z: P<List<E>>): String = "own ${z.next()}" }
fun <T, S : Shape<T>> viaBound(s: S): T = s.f()

fun main() {
    println(Y(listOf(5)).n()); println(yy(listOf(5))); println(yy(listOf<Any>("a", 1))); println(yy(listOf<Int?>(null)))
    println(Sec(9).xs); println(Der(4).z.next()); println(Texts("w").z.next())
    println(Box(3).wrap()); println(Box("s").wrap(listOf("q"))); println(Box(3).both("r")); println(Box("e").ext())
    val d = D(7)
    println(d.zs.next()); println(d.copy(a = 8).zs.next()); println(D("k").copy(zs = Z(listOf("m"))).zs.next())
    println(nested(4)); println(size<String>()); println(lam("z")); println(put(7)); println(put<Int?>(8))
    val l = Last("a")
    println(l.put("b")); println(l.put("c"))
    println(rec(listOf(6), 2)); println(inside("u")); println(order(log(1), d = log(4)))
    println(Sq(4).f()); println(Sq(4).f(n = 2)); println(Inherits(1).f()); println(Overrides("b").f())
    val o: Op<List<Int>> = Overrides(3)
    println(o.f()); println(viaBound<Int, Sq>(Sq(8)))
}
