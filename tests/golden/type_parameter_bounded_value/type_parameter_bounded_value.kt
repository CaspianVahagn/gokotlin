// P-587: an S, S? or List<S> that goes where a T is expected, with S : T; the output is the one of JVM Kotlin
open class A(val n: Int) { override fun toString() = "A$n" }
class B(n: Int) : A(n)
fun <T : Any, S : T> add(xs: MutableList<T>, b: S?) { if (b != null) xs += b }
fun <T : Any, S : T> add2(xs: MutableList<T>, b: S?) { if (b != null) { xs.add(b); xs.add(0, b); xs[1] = b } }
fun <T : Any, S : T> put(m: MutableMap<String, T>, b: S?) { if (b != null) { m["k"] = b; m.put("j", b) } }
fun <T : Any, S : T> put2(m: LinkedHashMap<String, T>, b: S?) { if (b != null) { m["k"] = b; m.put("j", b); m += "p" to b } }
fun <T : Any, S : T> addSet(m: MutableSet<T>, b: S?) { if (b != null) { m += b; m.add(b) } }
fun <T : Any, S : T> addL(m: LinkedHashSet<T>, b: S?) { if (b != null) { m += b; m.add(b) } }
fun <T : Any, S : T> addAll(xs: MutableList<T>, b: List<S>) { xs.addAll(b); xs += b }
fun <T : Any, S : T> addSome(xs: MutableList<T>, b: S?) { if (b != null) xs.addAll(listOf(b)); xs.addAll(listOfNotNull(b)) }
fun <T, S : T> up(b: S?): T? = b
fun <T, S : T> upVal(b: S): T = b
fun <T, S : T> upN(b: S): T? = b
fun <T, S : T> upLocal(b: S?): T? { val x: T? = b; return x }
fun <T, S : T> upElse(b: S?, d: T): T = b ?: d
fun <T, S : T> addN(xs: MutableList<T?>, b: S?) { xs += b; xs.add(b) }
fun <T : Any, S : T> narrow(b: S?): T? { if (b == null) return null; return b }
fun <T : Any, S : T> narrow2(b: S?): T { if (b == null) throw IllegalStateException("x"); val r: T = b; return r }
fun <T : Any, S : T> elvis(xs: MutableList<T>, b: S?, d: S) { xs += b ?: d; xs.add(b ?: return) }
fun <T : Any, U : T, S : U> deep(xs: MutableList<T>, b: S?) { if (b != null) xs += b }
fun <T, S : T> pass(b: S?): T? = up<T, S>(b)
fun <T> take(x: T?): String = x.toString()
fun <T, S : T> call(b: S?): String = take<T>(b)
class Bag<T : Any> { val xs = mutableListOf<T>(); var last: T? = null; fun <S : T> put(b: S?) { last = b; if (b != null) xs += b }; fun <S : T> first(b: S?): T? = b ?: xs.firstOrNull() }
fun main() {
    val xs = mutableListOf<A>(); add(xs, B(1)); add<A, B>(xs, null); add2(xs, B(2)); addAll(xs, listOf(B(3))); addSome(xs, B(4)); println(xs)
    val ns = mutableListOf<Any>(); add(ns, 1); add<Any, Int>(ns, null); add2(ns, "x"); addSome<Any, Int>(ns, 5); addAll(ns, listOf(1.5)); println(ns)
    val m = mutableMapOf<String, Any>(); put(m, 5); println(m["k"]); println(m["j"]); val l = linkedMapOf<String, Any>(); put2(l, 7); println(l)
    val s = mutableSetOf<Int>(); addSet(s, 1); println(s); val ls = linkedSetOf<String>(); addL(ls, "a"); println(ls)
    println(up<Any, Int>(3)); println(up<Any, Int>(null)); println(up<A, B>(B(1))); println(up<A, B>(null)); println(up<Any?, Int?>(null)); println(upVal<Any, Int>(3)); println(upN<Any, Int>(3)); println(upLocal<Any, String>("s")); println(upLocal<Any, String>(null)); println(upElse<Any, Int>(null, "d")); println(upElse<Any, Int>(2, "d"))
    val nn = mutableListOf<Any?>(); addN<Any?, Int>(nn, 1); addN<Any, Int>(nn, null); println(nn)
    println(narrow<Any, Int>(1)); println(narrow<Any, Int>(null)); println(narrow2<Any, Int>(4)); val ev = mutableListOf<Any>(); elvis<Any, Int>(ev, null, 2); elvis<Any, Int>(ev, 3, 2); println(ev); deep<Any, Any, Int>(ev, 9); println(ev); println(pass<Any, Int>(4)); println(call<Any, Int>(4)); println(call<Any, Int>(null))
    more(); val b = Bag<Any>(); b.put(1); println(b.last); b.put("q"); b.put<Int>(null); println(b.last); println(b.xs); println(b.first<Int>(null)); println(b.first(8))
}
fun <T, S : T> legacy(xs: MutableList<S?>, b: S?): T? { xs.add(b); return xs.firstOrNull() }
fun <T, S : T> widenList(b: List<S>): List<T> = b
fun <T : Any, S : T> look(m: Map<S, Int>, k: S): Int? = m[k]
fun <T : Any, S : T> setPut(m: MutableMap<T, Int>, k: S): Int? { m[k] = 1; m += k to 2; return m[k] }
fun <T : Any, S : T> pairs(m: MutableMap<String, T>, b: List<Pair<String, S>>) { for ((k, v) in b) m[k] = v; m += b }
fun <T : Any, S : T> maps(m: MutableMap<String, T>, b: Map<String, S>) { m.putAll(b); m += b }
fun <T : Any, S : T> arr(xs: Array<T>, b: S?) { if (b != null) xs[0] = b }
fun <T : Any, S : T> deque(d: ArrayDeque<T>, b: S?) { if (b != null) { d.addLast(b); d.addFirst(b); d += b; d.add(b) } }
fun <T : Any, S : T> lam(b: S?, f: (T) -> String): String? = b?.let { f(it) }
fun <T : Any, S : T> letAdd(xs: MutableList<T>, b: S?) { b?.let { xs.add(it) }; b?.also { xs += it }; listOfNotNull(b).forEach { xs.add(it) } }
fun <T : Any, S : T> has(xs: List<T>, b: S?): Boolean = b != null && b in xs && xs.indexOf(b) >= 0
fun more() {
    println(legacy<Any?, Int?>(mutableListOf(), 3)); println(legacy<Any?, String?>(mutableListOf(), null)); println(widenList<Any, Int>(listOf(1, 2))); println(widenList<Any?, Int?>(listOf(1, null)))
    println(look<Any, String>(mapOf("a" to 1), "a")); val mk = mutableMapOf<String, Int>(); println(setPut<String, String>(mk, "q")); println(mk)
    val m = mutableMapOf<String, Any>(); pairs(m, listOf("a" to 1)); println(m); maps(m, mapOf("a" to "z")); println(m)
    val a = arrayOf<Any>(0); arr(a, "x"); println(a[0]); val d = ArrayDeque<Any>(); deque(d, 1); println(d); println(lam<Any, Int>(2) { "l$it" }); println(lam<Any, Int>(null) { "l$it" })
    val l = mutableListOf<Any>(); letAdd(l, 5); letAdd<Any, Int>(l, null); println(l); println(has<Any, Int>(l, 5)); println(has<Any, Int>(l, 6)); println(has<Any, Int>(l, null))
}
