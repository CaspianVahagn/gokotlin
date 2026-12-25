// P-510 (ADR-0021, amendments): `class Z<A> : P<A?>` needs a nullable type argument, also where a declaration only hands its own parameter on, or an anonymous object in it does so (P-550).
interface P<T> { fun next(): T }
interface Mid<M> : P<M?>
class Z<A>(val xs: List<A>) : P<A?> { override fun next(): A? = xs.firstOrNull() }
class Lists<A>(val x: A) : P<List<A?>> { override fun next(): List<A?> = listOf(x, null) }
class Y<B>(xs: List<B>) : P<B?> by Z(xs)
class M<A>(val a: A) : Mid<A> { override fun next(): A? = a }
abstract class Base<T>(val x: T)
class Sub<A>(a: A) : Base<A?>(a)
class Holder<T>(val item: T) { val items: List<T?> = listOf(item, null); fun last(): T? = items[1] }
class Wraps<B>(val b: B) { val h = Holder(b); fun last(): B? = h.last() }
fun <C> uses(xs: List<C>): Boolean = Z(xs).next() == null
fun <C> last(x: C): String = "${Holder(x).last()}"
fun <C> first(x: C): String = last(x)
fun <C> lazily(xs: List<C>): Any = object : P<C?> { override fun next(): C? = xs.firstOrNull() }
class Shop<A>(val xs: List<A>) { fun reads(): P<Int> = object : P<Int> { override fun next(): Int = xs.size } }

fun main() {
    val p: P<Int?> = Z(listOf(4))
    println(Z(listOf(4)).next())
    println(Z<String>(listOf("a")).xs.size)
    println(Lists(1).next()); println(Y(listOf(1)).next()); println(M(1).next()); println(Sub(1).x)
    println(uses(listOf(1))); println(last(1)); println(first("a")); println(Wraps(1).last())
    println(uses(listOf<Int?>(1))); println(first<String?>("a")); println(p.next()); val a = lazily(listOf(1)); val b = lazily(listOf<Int?>(1)); println(a is Int); println(b is Int)
}
