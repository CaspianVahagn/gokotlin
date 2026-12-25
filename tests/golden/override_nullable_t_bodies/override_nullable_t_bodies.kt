// P-487: bodies of overrides with a `T?`: `try` with a result, anonymous objects, local and private classes, an operator, member references, collection functions.
interface Source<T> { fun next(): T?; fun put(x: T?, n: Int): String; operator fun get(i: Int): T? }
class Err(m: String) : Exception(m)
private class Priv : Source<Int> {
    override fun next(): Int? = try { compute(3) } catch (e: Err) { null } finally { print("f ") }
    private fun compute(x: Int): Int { if (x > 2) throw Err("x"); return x }
    override fun put(x: Int?, n: Int): String { val f = { x?.plus(n) }; val o = object : Source<Int> { override fun next(): Int? = x; override fun put(x: Int?, n: Int): String = "$x/$n"; override fun get(i: Int): Int? = x ?: i }; return "${f()} ${o.next()} ${o.put(x, 2)} ${o[4]}" }
    override fun get(i: Int): Int? { for (k in 0..i) { try { if (k == 2) return k; if (i > 5) return null } catch (e: Err) { return 9 } }; return null }
}
class W(val k: Int) : Source<Int> {
    override fun next(): Int? = when (k) { 1 -> 5; 2 -> null; 3 -> throw Err("w"); else -> if (k > 10) k else { val z = k * 2; z } }
    override fun put(x: Int?, n: Int): String { var c = x; if (c == null) c = n; if (x != null && x > 3) return "big ${x * n}"; return when (x) { null -> "nil"; 1 -> "one"; in 2..3 -> "few"; else -> "neg$c" } }
    override fun get(i: Int): Int? = if (i == 0) error("zero") else i.takeIf { it > 1 }
}
fun make(v: Int?): Source<Int> = object : Source<Int> { override fun next(): Int? = v; override fun put(x: Int?, n: Int): String { val y: Int? = x; return "$y$n" }; override fun get(i: Int): Int? = TODO("nope") }
fun <T> firstOf(s: Source<T>): T = s.next() ?: throw Err("none")
fun main() {
    val p = Priv(); println(p.next()); println(p.put(3, 2)); println(p.put(null, 7)); println(p[3]); println(p[9]); println(p[0])
    for (k in listOf(1, 2, 4, 11)) println(W(k).next()); try { W(3).next() } catch (e: Err) { println(e.message) }
    val w = W(1); println(w.put(null, 2)); println(w.put(1, 2)); println(w.put(3, 2)); println(w.put(9, 2)); println(w.put(9, 3)); println(w.put(-1, 2)); println(w[1]); println(w[2]); try { println(w[0]) } catch (e: IllegalStateException) { println(e.message) }
    val m = make(3); println(m.next()); println(m.put(null, 2)); println(m.put(4, 2)); try { m[1] } catch (e: NotImplementedError) { println(e.message) }; println(make(null).next())
    println(firstOf(w)); println(firstOf(make(8)) + 1); try { firstOf(make(null)) } catch (e: Err) { println(e.message) }
    val r: () -> Int? = w::next; println(r()); val u: (W) -> Int? = W::next; println(u(W(2))); val q: (Int?, Int) -> String = w::put; println(q(null, 1)); println(q(1, 1)); val mm: (Source<Int>) -> Int? = Source<Int>::next; println(mm(w))
    println(listOf(W(1), W(2), W(4)).map { it.next() }); println(listOf(W(1), W(2), W(4)).mapNotNull { it.next() }); println(listOf(W(1), W(2)).map(W::next)); println(generateSequence { p[9] ?: w.next().takeIf { false } }.toList())
    class Loc(val z: Int) : Source<Int> { override fun next(): Int? = z; override fun put(x: Int?, n: Int): String = x.toString(); override fun get(i: Int): Int? = i + z }
    println(Loc(3).next()); println(Loc(3).put(null, 2)); println(Loc(3)[1]); val any: Any = Loc(4); if (any is Loc) println(any.next()?.plus(1)); w.next(); w.next()?.let { println("let $it") }; w.next().also { println(it) }
}
