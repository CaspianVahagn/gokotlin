// P-487: an override with a `T?` in a generic class, read through `Ints<*>`; type arguments `List<A>` and `Pair<A, B>`.
interface Source<T> { fun next(): T?; val last: T? }
class Ints<A>(val a: A, override val last: Int?) : Source<Int> { override fun next(): Int? = last?.plus(1) }
class Lst<A>(val a: A?) : Source<List<A>> { override fun next(): List<A>? = a?.let { listOf(it) }; override val last: List<A>? get() = null }
class Two<A, B>(val a: A?, val b: B) : Source<Pair<A, B>> { override fun next(): Pair<A, B>? = a?.let { Pair(it, b) }; override val last: Pair<A, B>? = null }
open class Op<A>(val a: A) : Source<String> { override fun next(): String? = "op$a"; override val last: String? = null }
class Op2 : Op<Int>(3) { override fun next(): String? = super.next()?.uppercase() }
fun st(x: Ints<*>): Int = (x.next() ?: 0) + (x.last ?: 0)
fun so(x: Op<*>): String? = x.next()
fun <T> gen(s: Source<T>, d: T): T { val x = s.next(); return x ?: d }
fun <A> inGen(a: A, l: Lst<A>): Int { val xs = l.next(); val s: Source<List<A>> = l; return (xs?.size ?: 0) + (s.next()?.size ?: 0) }
fun main() {
    println(st(Ints("a", 4))); println(st(Ints(1, null))); println(so(Op(1))); println(so(Op2())); val o: Op<Int> = Op2(); println(o.next()?.length); println(o.last)
    println(gen(Ints("x", 1), 5)); println(gen(Ints("x", null), 5)); println(gen(Lst("q"), listOf())); println(gen(Lst<Int>(null), listOf(4)))
    println(inGen(3, Lst(3))); println(Two(1, "b").next()?.second); println(Two<Int, String>(null, "b").next()); println(Two(1, 2).last)
    val any: Any = Ints("k", 9); if (any is Ints<*>) println(any.next()); if (any is Source<*>) println("source")
}
