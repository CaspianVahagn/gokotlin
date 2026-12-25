// P-491: a `T?` of another declaration read where `List<A?>` makes `A?` the Go type `A` (ADR-0021).
interface Src<T> { fun next(): T?; val p: T?; fun put(x: T?): Boolean }
class L<T>(val v: T?) : Src<T> { override fun next(): T? = v; override val p: T? get() = v; override fun put(x: T?): Boolean = x == null }
fun <T> pass(x: T?): T? = x
class G<A>(val xs: List<A?>, val s: Src<A>) { fun f(): A? = s.next(); fun g(): A? = s.p; fun h(x: A?): Boolean = s.put(x); fun i(): A? = pass(xs.firstOrNull()); fun j(): A? { val v = s.next() ?: return null; return v } }
fun <A> top(xs: List<A?>, s: Src<A>): A? = s.next() ?: xs.firstOrNull()
fun main() { val g = G<Int?>(listOf(1, null), L(3)); println(g.f()); println(g.g()); println(g.h(null)); println(g.i()); println(g.j()); println(top<Int?>(listOf(4), L(null))) }
