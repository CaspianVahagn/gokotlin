// P-491: such a lambda in generic code, with default members, inherited methods, wider function values, a `var` that changes later, nested conversions.
fun interface Src<T> { fun next(): T? }
fun interface Cb<T> { fun on(x: T?): Boolean; fun both(a: T?, b: T?): Boolean = on(a) && on(b); fun not(x: T?) = !on(x) }
interface Base<T> { fun go(x: T?, n: Int): T? }
fun interface IntOp : Base<Int>
fun interface Named2<T> : Base<T> { fun twice(x: T?): T? = go(go(x, 1), 2) }
@JvmInline value class Id(val v: Int)
enum class E { A, B }
class Dog(val n: String)
fun <T> gen(x: T?): Src<T> = Src { x }
fun <T> genCb(d: T): Cb<T> = Cb { it == d || it == null }
class Hold<T>(val s: Src<T>) { fun f(): T? = s.next(); val g: Src<T> = Src { s.next() } }
fun <T> fromList(xs: List<T>): Src<T> { var i = 0; return Src { if (i < xs.size) xs[i++] else null } }
fun run3(op: IntOp): String = "${op.go(1, 2)} ${op.go(null, 3)}"
class Cnt { var n = 0; fun inc(): Int? { n++; return if (n > 2) null else n }; val s: Src<Int> = Src(::inc); fun isTwo(x: Int?): Boolean = x == 2 }
fun mk(): () -> Int? { println("mk"); return { 5 } }
fun main() {
    println(gen<Int?>(3).next()); println(gen<String?>(null).next()); println(genCb<Int?>(4).on(4)); println(genCb<String?>("x").on(null)); println(Hold<String?>(gen("h")).f()); println(Hold<Int?>(gen(2)).g.next()); val fl = fromList<Int?>(listOf(1, null, 3)); println("${fl.next()} ${fl.next()} ${fl.next()} ${fl.next()}")
    println(run3 { x, n -> x?.plus(n) }); println(run3 { x, _ -> x ?: -1 }); println(run3(IntOp { _, _ -> null })); val tw = Named2<Int> { x, n -> if (x == null) n else x * 10 + n }; println(tw.twice(null)); println(tw.twice(7)); println((tw as Base<Int>).go(3, 4))
    val cb = Cb<Int> { it == null || it > 2 }; println(cb.both(null, 3)); println(cb.both(1, null)); println(cb.not(1))
    val c = Cnt(); println("${c.s.next()} ${c.s.next()} ${c.s.next()}"); println(Cb(c::isTwo).on(2)); println(Cb<Int>(c::isTwo).on(null))
    val s = Src(mk()); println(s.next()); println(s.next()); var f: () -> Int? = { 1 }; val sv = Src(f); f = { 2 }; println(sv.next()); println(f())
    println(Src<Int>(fun(): Int = 5).next()); println(Src<Int>(fun(): Int? { return null }).next()); println(Cb<String>(fun(x: Any?): Boolean = x is String).on("a")); println(Src<Dog>(fun(): Dog = Dog("w")).next()?.n)
    println(Src<Id> { Id(4) }.next()?.v); println(Src<Id> { null }.next()); println(Cb<Id> { it?.v == 3 }.on(Id(3))); println(Src { E.B }.next()); println(Cb<E> { when (it) { E.A -> true; null -> true; else -> false } }.on(E.B)); println(Cb<E> { it == null }.on(null))
    println(Src<Any> { "any" }.next()); println(Src<Any> { 3 }.next()); println(Src<Any> { null }.next()); println(Src<Pair<Int, String>> { 1 to "a" }.next()?.second); println(Src<Map<String, Int>> { mapOf("k" to 1) }.next()?.get("k")); println(Src<Double> { 1.5 }.next()); println(Src<Long> { 7 }.next()); println(Cb<Long> { it == 7L }.on(7)); println(Src<Char> { 'c' }.next())
    println(Src<() -> Int> { { 9 } }.next()?.invoke()); println(Src<() -> Int> { null }.next() == null); println(Cb<() -> Int> { it != null && it() == 2 }.on { 2 }); println(Cb<() -> Int> { it == null }.on(null))
    val nested = Src<Src<Int>> { Src { 6 } }; println(nested.next()?.next()); println(Src<Int> { val x = c.inc() ?: return@Src 40; x }.next()); println(Src<Int> { if (c.n > 100) return@Src null; try { c.n } finally { print("z") } }.next()); println(Src<Int> { listOf(1).getOrNull(6) }.next()); println(Src<Int> { run { null } }.next())
}
