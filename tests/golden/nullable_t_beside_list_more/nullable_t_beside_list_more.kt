// P-491: overrides, arguments, elvis and lists there.
interface Src<T> { fun next(): T?; val last: T? get() = null; fun put(x: T?): Boolean = x == null }
class L<T>(val v: T?) : Src<T> { override fun next(): T? = v; override val last: T? get() = v }
class ListOfNullable<A>(val xs: List<A?>) : Src<A> { var i = 0; override fun next(): A? = if (i < xs.size) xs[i++] else null; override val last: A? get() = xs.lastOrNull(); override fun put(x: A?): Boolean = x in xs }
class NullableArg<A>(val xs: List<A>) : Src<A?> { override fun next(): A? = xs.firstOrNull(); override fun put(x: A?): Boolean = if (x == null) super.put(x) else x == xs[0]; fun again(): A? = next() ?: xs.lastOrNull(); fun viaPut(a: A): Boolean = put(a) && !put(null) }
open class Keep<A>(var cur: A?) : Src<A> { override fun next(): A? = cur; override fun put(x: A?): Boolean { val same = x == cur; cur = x; return same } }
class Sub<A>(val all: List<A?>) : Keep<A>(all.firstOrNull()) { override fun next(): A? = super.next() ?: all.getOrNull(1); fun reset(a: A): Boolean = put(a) }
class G<A>(val xs: List<A?>, val s: Src<A>) { fun f(): A? = s.next(); val g: A? get() = s.last; fun h(x: A?): Boolean = s.put(x); fun k(a: A): Boolean = s.put(a); fun m(): List<A?> = listOf(s.next(), s.last, null); fun n(): String = "${s.next()} ${s.next() == xs[0]} ${s.next() ?: "none"}"; fun o(d: A): A = s.next() ?: d; fun p(): A { val v = s.next(); if (v != null) return v; return xs[0]!! } }
fun <A> copy(from: Src<A>, to: MutableList<A?>): Int { to.add(from.next()); to += from.last; return to.size }
class Dog(val n: String) { override fun toString() = n }
fun main() {
    val l = ListOfNullable<Int?>(listOf(1, null, 3)); println("${l.next()} ${l.next()} ${l.next()} ${l.next()} ${l.last} ${l.put(3)} ${l.put(9)} ${l.put(null)}"); val ls: Src<Int?> = l; println(ls.last); println(ls.put(null))
    val d = ListOfNullable<Dog?>(listOf(null, Dog("a"))); println("${d.next()} ${d.next()} ${d.next()} ${d.last}"); val s2: Src<String?> = ListOfNullable(listOf("q")); println(s2.next()); println(s2.next())
    val n = NullableArg<Int?>(listOf(4, 5)); println("${n.next()} ${n.put(4)} ${n.put(null)} ${n.again()} ${n.viaPut(4)} ${n.last}"); println(NullableArg<Int?>(emptyList()).next()); println(NullableArg<Dog?>(emptyList()).again()); val ns: Src<Int?> = n; println(ns.next()); println(ns.put(5)); println(NullableArg<Dog?>(listOf(Dog("z"))).next()?.n)
    val sb = Sub<Int?>(listOf(null, 8)); println("${sb.next()} ${sb.reset(3)} ${sb.next()} ${sb.put(3)} ${(sb as Keep<Int?>).put(null)} ${sb.cur}")
    val g = G<Int?>(listOf(7, null), L(7)); println("${g.f()} ${g.g} ${g.h(null)} ${g.k(null)} ${g.k(1)} ${g.m()} ${g.n()} ${g.o(3)} ${g.p()}"); val gn = G<Int?>(listOf(7), L(null)); println("${gn.f()} ${gn.g} ${gn.m()} ${gn.n()} ${gn.o(3)} ${gn.p()}")
    val gd = G<Dog?>(listOf(Dog("x")), L(Dog("y"))); println("${gd.f()} ${gd.m()} ${gd.o(null)} ${gd.p()}"); val gs = G<String?>(listOf("x"), L(null)); println("${gs.f()} ${gs.o("d")} ${gs.p()} ${gs.k("")}")
    val out = mutableListOf<Int?>(); println(copy<Int?>(L(2), out)); println(out)
}
