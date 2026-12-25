// P-583: a `T?` that Kotlin has narrowed as an operand of a comparison and as an argument; the expected output is that of JVM Kotlin
class D(val n: Int) : Comparable<D> { override fun compareTo(other: D) = n - other.n; override fun toString() = "D$n" }
@JvmInline value class V(val n: Int) : Comparable<V> { override fun compareTo(other: V) = n - other.n }
enum class E { A, B }
interface Cmp<T> { fun lt(a: T, b: T): Boolean; fun eat(t: T): String }
class CI<T : Comparable<T>> : Cmp<T> { override fun lt(a: T, b: T) = a < b; override fun eat(t: T) = "eat $t" }
fun <T : Comparable<T>> gt(a: T, b: T?): Boolean = b != null && a > b
fun <T : Comparable<T>> lt(a: T, b: T?): Boolean = b != null && b < a
fun <T : Comparable<T>> both(a: T?, b: T?): Int = if (a != null && b != null) a.compareTo(b) else if (a == null && b == null) 0 else if (a == null) -1 else 1
fun <T : Comparable<T>> maxl(xs: List<T>): T? { var m: T? = null; for (x in xs) if (m == null || x > m) m = x; return m }
fun <T : Comparable<T>> minl(xs: List<T>): T? { var m: T? = null; for (x in xs) { val k = m; if (k == null || k >= x) m = x }; return m }
fun <T : Comparable<T>> elv(a: T, b: T?): T = maxOf(a, b ?: a)
fun <T : Comparable<T>> mx(a: T, b: T?): T = if (b == null) a else maxOf(a, b)
fun <T : Comparable<T>> bang(a: T, b: T?): Boolean = a <= b!!
fun <T : Comparable<T>> bang2(a: T, b: T?): Boolean { b!!; return a <= b }
fun <T : Comparable<T>> early(a: T, b: T?): Boolean { if (b == null) return false; return a.compareTo(b) >= 0 }
fun <T : Comparable<T>> wh(a: T, b: T?): String = when { b == null -> "null"; a < b -> "less"; a > b -> "more"; else -> "same" }
fun <T : Comparable<T>> wh2(a: T, b: T?): String = when (b) { null -> "null"; a -> "same"; else -> if (a >= b && a <= b) "in" else "out" }
fun <T : Comparable<T>> rng(x: T, a: T?, b: T?): Boolean = a != null && b != null && x >= a && x <= b
fun <T : Comparable<T>> rng2(x: T?, a: T, b: T): Boolean = x != null && x >= a && x <= b
fun <T : Comparable<T>> eq(a: T, b: T?): Boolean = b != null && a == b
fun <T> eq2(a: T?, b: T?): Boolean = a != null && b != null && a == b
fun <T : Comparable<T>> coerce(a: T, b: T?): T = if (b != null) a.coerceAtLeast(b) else a
fun <T : Comparable<T>> memb(c: Cmp<T>, a: T, b: T?): String = if (b != null && c.lt(a, b)) c.eat(b) else "no"
fun <T : Comparable<T>> own(a: T, b: T?): String { val f: (T) -> Boolean = { it > a }; return if (b != null && f(b)) "f" else "nf" }
fun <T : Comparable<T>> cmpBy(a: T, b: T?): Int = if (b == null) 9 else compareValues(a, b)
fun <T : Comparable<T>> cmpr(c: Comparator<T>, a: T, b: T?): Int = if (b == null) 9 else c.compare(a, b)
fun <T : Comparable<T>> lst(xs: MutableList<T>, b: T?): Int { if (b != null) { xs.add(b); xs[0] = b; if (b in xs) return xs.indexOf(b) }; return -1 }
fun <T : Comparable<T>> col(b: T?): String { if (b == null) return "-"; val l = listOf(b); val p = b to b; val s = setOf(b); return "$l $p $s ${l.contains(b)}" }
fun <T : Comparable<T>> hsh(a: T, b: T?): Boolean = b != null && a.hashCode() == b.hashCode() && a.equals(b) && a.toString() == b.toString()
fun <T : Comparable<T>> mp(m: MutableMap<String, T>, k: String, v: T) { val o = m[k]; if (o == null || v > o) m[k] = v }
class Best<T : Comparable<T>> {
    private var best: T? = null
    val lim: T? = null
    fun offer(x: T): Boolean { val b = best; if (b == null || x > b) { best = x; return true }; return false }
    fun fits(x: T): Boolean = lim == null || x < lim
    fun get(): T? = best
}
class Hold<T : Comparable<T>>(val v: T?) { fun over(x: T) = v != null && x > v; fun under(x: T) = v != null && v > x }
fun <T : Comparable<T>> Hold<T>.ext(x: T) = v != null && x > v
fun <T : Comparable<T>> T?.recv(x: T) = this != null && x > this
fun <T : Comparable<T>> lam(xs: List<T>, b: T?): List<T> = if (b == null) xs else xs.filter { it > b }
fun <K : Comparable<K>, T> maxBy2(xs: List<T>, f: (T) -> K): T? { var bk: K? = null; var bt: T? = null; for (x in xs) { val k = f(x); if (bk == null || k > bk) { bk = k; bt = x } }; return bt }
fun <T : Comparable<T>, S : T> sub(a: T, b: S?): Boolean = b != null && a > b

fun <T, S : T> up(b: S?, xs: MutableList<T>): Int { if (b != null) { xs.add(b); val y: T = b; xs.add(y) }; return xs.size }
fun <T : Comparable<T>, S : T> up2(b: S?, xs: MutableList<T>): Int { if (b != null) { xs.add(b); val y: T = b; xs.add(y) }; return xs.size }
fun <T : Comparable<T>> many(b: T?, f: (T) -> String): String {
    if (b == null) return "null"
    val m = mutableMapOf<String, T>(); m["a"] = b; m.put("b", b); val mk = mutableListOf<Pair<T, Int>>(); mk.add(Pair(b, 1)); mk += b to 2
    val s = mutableListOf(b); s.add(0, b); s += b; s.remove(b); val d = mutableSetOf(b); d.add(b); d.contains(b)
    val sb = StringBuilder(); sb.append(b); val r = Result.success(b); val a = arrayListOf(b, b); val tr = Triple(b, b, 1)
    val z = b; val q = listOf(z) + b; val o = run { b }; val l = b.let { it }; val u: T = if (s.size > 1) b else z
    return f(b) + m + mk + s + d + sb + r.getOrNull() + a + tr + q + o + l + u + listOf(b).contains(b) + listOf(b).indexOf(b) + listOf(1).map { b } + listOf(b).count { it == b } + maxOf(b, z) + minOf(b, z) + listOf(b).fold(b) { x, y -> if (x < y) y else b }
}
fun <T : Comparable<T>> cv(a: T?, b: T?): Int = compareValues(a, b)
fun <T> sel(a: T, b: T, f: (T) -> String?): Int = compareValues(f(a), f(b))
fun main() {
    println("${up<Any, Int>(1, mutableListOf())} ${up<String, String>("a", mutableListOf())} ${up2(1, mutableListOf(2))} ${up2(D(1), mutableListOf(D(2)))}")
    println(many(3) { "<$it>" }); println(many("s") { "<$it>" }); println(many(D(3)) { "<$it>" }); println(many(null as Int?) { "" })
    println("${cv(1, 2)} ${cv(null, 2)} ${cv(D(2), D(1))} ${cv(D(2), null)} ${cv<Int>(null, null)} ${sel(1, 2) { if (it > 1) "x" else null }}")
    println("${gt(2, 1)} ${gt(1, 2)} ${gt(1, null)} ${gt("b", "a")} ${gt(D(2), D(1))} ${gt(D(2), null)} ${gt(V(2), V(1))} ${gt(E.B, E.A)} ${gt(2.5, 1.5)} ${gt('b', 'a')} ${gt(true, false)}")
    println("${lt(2, 1)} ${lt("b", "a")} ${lt(D(2), D(1))}")
    println("${both(1, 2)} ${both<Int>(null, null)} ${both(null, 2)} ${both(D(4), D(2))} ${both(D(4), null)}")
    println("${maxl(listOf(3, 9, 4))} ${maxl(listOf("a", "c", "b"))} ${maxl(listOf(D(3), D(7), D(1)))} ${maxl(listOf<Int>())}")
    println("${minl(listOf(3, 9, 4))} ${minl(listOf("b", "a", "c"))} ${minl(listOf(D(3), D(7), D(1)))} ${minl(listOf<Int>())}")
    println("${elv(1, 2)} ${elv(1, null)} ${mx("a", "b")} ${mx(D(1), D(2))} ${mx(1, null)}")
    println("${bang(1, 2)} ${bang2(3, 2)} ${early(3, 2)} ${early(3, null)} ${wh(1, 2)} ${wh(2, 1)} ${wh(2, 2)} ${wh(2, null)} ${wh2(1, 1)} ${wh2(1, null)} ${wh2(1, 2)}")
    println("${rng(2, 1, 3)} ${rng(2, null, 3)} ${rng("b", "a", "c")} ${rng2(2, 1, 3)} ${rng2(D(5), D(1), D(3))}")
    println("${eq(1, 1)} ${eq("a", null)} ${eq2(D(1), D(1))} ${eq2("a", "a")} ${coerce(1, 4)} ${coerce(D(1), D(4))}")
    println("${memb(CI(), 1, 2)} ${memb(CI(), D(1), D(2))} ${memb(CI(), "z", "b")} ${own(1, 2)} ${own(D(1), D(0))} ${cmpBy(1, 2)} ${cmpBy(D(2), D(1))} ${cmpr(reverseOrder(), 1, 2)}")
    println("${lst(mutableListOf(1, 2), 5)} ${lst(mutableListOf("a"), "q")} ${col(3)} ${col("s")} ${hsh(1, 1)} ${hsh("a", "b")}")
    val m = mutableMapOf("a" to 1); mp(m, "a", 3); mp(m, "a", 2); mp(m, "b", 2); println("${m["a"]} ${m["b"]}")
    val b = Best<Int>(); println("${b.offer(1)} ${b.offer(3)} ${b.offer(2)} ${b.get()} ${b.fits(1)}")
    val c = Best<D>(); println("${c.offer(D(1))} ${c.offer(D(3))} ${c.offer(D(2))} ${c.get()}")
    println("${Hold(3).over(4)} ${Hold(3).under(4)} ${Hold<Int>(null).over(4)} ${Hold("a").ext("b")} ${3.recv(4)} ${"z".recv("a")}")
    println("${lam(listOf(1, 2, 3), 1)} ${lam(listOf("a", "b"), "a")} ${maxBy2(listOf("aa", "b", "cccc")) { it.length }} ${sub(3, 2)}")
}
