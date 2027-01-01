// P-876: `put` and `remove` of a map whose result is read, and `getOrPut`, ask the key for its hashCode as often as the JVM does, for every kind of value.
var log = ""
class K(val n: Int) : Comparable<K> {
    override fun hashCode(): Int { log += "h$n "; return n % 7 }
    override fun equals(other: Any?) = other is K && other.n == n
    override fun toString() = "K$n"
    override fun compareTo(other: K) = n - other.n
}
@JvmInline value class V(val s: String)
data class P(val x: Int, val tags: List<String>)
enum class E { A, B }
fun show(name: String, v: Any?) { println("$name $v [$log]"); log = "" }
fun <T : Any> orPut(m: MutableMap<K, T>, k: K, d: () -> T): T = m.getOrPut(k, d)
fun <T> orPutN(m: MutableMap<K, T>, k: K, d: () -> T): T = m.getOrPut(k, d)
fun <T> swap(m: MutableMap<K, T>, k: K, v: T): T? = m.put(k, v)
fun <T> take(m: MutableMap<K, T>, k: K): T? = m.remove(k)
fun <X, T> swapAny(m: MutableMap<X, T>, k: X, v: T): T? = m.put(k, v)
fun early(m: MutableMap<K, Int>, k: K): String { val v = m.getOrPut(k) { return "none" }; return "v$v" }
class Box(val m: MutableMap<K, String> = mutableMapOf()) {
    fun rename(k: K, s: String): String = m.put(k, s) ?: "new"
    fun drop(k: K) = m.remove(k)
    operator fun get(k: K) = m.getOrPut(k) { "d${k.n}" }
}
fun main() {
    val a = K(1); val b = K(2); val a8 = K(8)
    val i = mutableMapOf(a to 1); val s = mutableMapOf(a to "s"); val n = mutableMapOf<K, Int?>(a to null, b to 2); val l = linkedMapOf(a to listOf(1)); val v = hashMapOf(a to V("v")); val e = mutableMapOf(a to E.A)
    val nn = mutableMapOf<K, String?>(a to null); val p = mutableMapOf(a to (1 to 2)); val d = mutableMapOf(a to 1.5); val bo = mutableMapOf(a to true); val any = mutableMapOf<K, Any>(a to 1)
    log = ""
    val o1 = i.put(a, 2)
    show("put", o1)
    show("put", i.put(a8, 3))
    show("put", s.put(a, "t"))
    show("put", s.put(b, "u"))
    show("put", n.put(a, 5))
    show("put", n.put(b, null))
    show("put", n.put(a8, 1))
    show("put", l.put(a, listOf(2)))
    show("put", l.put(b, emptyList()))
    show("put", v.put(a, V("w")))
    show("put", v.put(b, V("w")))
    show("put", e.put(a, E.B))
    show("put", e.put(b, E.B))
    show("put", nn.put(a, "x"))
    show("put", nn.put(a, null))
    show("put", p.put(a, 3 to 4))
    show("put", d.put(a, 2.5))
    show("put", bo.put(a, false))
    show("put", any.put(a, "q"))
    show("put", any.put(b, 2))
    show("maps", "$i $s $n $l $v $e $nn $p $d $bo $any".length)
    show("remove", i.remove(a))
    show("remove", i.remove(a))
    show("remove", s.remove(a)?.length)
    show("remove", s.remove(K(99)) ?: "none")
    show("remove", n.remove(b))
    show("remove", n.remove(a))
    show("remove", l.remove(a))
    show("remove", v.remove(a)?.s)
    show("remove", e.remove(a)?.name)
    show("remove", nn.remove(a))
    show("remove", p.remove(a)?.first)
    show("remove", d.remove(a))
    show("remove", bo.remove(a) == false)
    show("remove", any.remove(a) is String)
    if (i.put(b, 4) == null) show("if", i)
    when (val x = i.remove(b)) { null -> show("null", ""); 4 -> show("four", x); else -> show("else", x) }
    var c = 0; c += i.put(b, 7) ?: 10; c += i.put(b, 8) ?: 10; show("sum", c)
    i.put(a, 1); i.remove(a); val f: () -> Int? = { i.remove(b) }; show("lambda", f()); val g: (Int) -> Unit = { i.put(K(it), it) }; g(5)
    show("unit", i)
    listOf(1, 2).forEach { i.put(K(it), it) }; show("each", i)
    show("map", listOf(1, 2, 3).map { i.put(K(it), it * 2) })
    show("nested", i.put(K(1), i.remove(K(2)) ?: 0))
    show("i", i)
    show("orPut", i.getOrPut(a) { 1 })
    show("orPut", i.getOrPut(K(20)) { 20 })
    show("orPut", s.getOrPut(a) { "z" })
    show("orPut", s.getOrPut(a) { "y" }.length)
    show("orPut", n.getOrPut(a) { null })
    show("orPut", n.getOrPut(a) { 3 })
    show("orPut", n.getOrPut(a) { 4 })
    show("orPut", l.getOrPut(a) { listOf(9) }.size)
    show("orPut", v.getOrPut(a) { V("n") }.s)
    show("orPut", e.getOrPut(a) { E.A })
    show("orPut", nn.getOrPut(a) { null })
    show("orPut", nn.getOrPut(a) { "nn" })
    show("orPut", p.getOrPut(a) { 7 to 8 }.second)
    show("orPut", d.getOrPut(a) { 0.5 } + 1)
    show("orPut", bo.getOrPut(a) { true } && c > 0)
    show("orPut", any.getOrPut(a) { listOf(1) })
    i.getOrPut(a) { 3 }; i.getOrPut(K(30)) { 3 }; show("dropped", i.size)
    val value = 5; val key = a; val x = i.getOrPut(K(31)) { value + key.n }; val y = i.getOrPut(K(32)) { value }; show("names", "$x $y $value"); i[K(31)] = i.getOrPut(K(31)) { 0 } + 1; show("inc", i[K(31)])
    show("generic", orPut(i, K(40)) { 4 })
    show("generic", orPut(s, K(40)) { "4" })
    show("generic", orPutN(n, K(40)) { null })
    show("generic", orPutN(n, K(40)) { 1 })
    show("generic", swap(i, a, 6))
    show("generic", swap(s, K(41), "6"))
    show("generic", take(i, a))
    show("generic", take(s, K(42)))
    show("any", swapAny(mutableMapOf(1 to 2), 1, 3))
    show("early", early(i, a))
    show("early", early(i, K(40)))
    val box = Box()
    show("box", box.rename(a, "1"))
    show("box", box.rename(a, "2"))
    show("box", box[a])
    show("box", box[b])
    show("box", box.drop(a))
    show("box", box.drop(a))
    val ps = mutableMapOf(P(1, listOf("a")) to 1)
    show("data", ps.put(P(1, listOf("a")), 2))
    show("data", ps.getOrPut(P(2, listOf())) { 3 })
    show("data", ps.remove(P(1, listOf("a"))))
    show("data", ps)
    val ds = mutableMapOf(0.0 to "zero")
    show("double", ds.put(-0.0, "neg"))
    show("double", ds.getOrPut(Double.NaN) { "nan" })
    show("double", ds.getOrPut(Double.NaN) { "nan2" })
    show("double", ds.remove(0.0))
    show("double", ds)
    val memo = mutableMapOf<List<Int>, Long>()
    fun ways(at: List<Int>): Long {
        if (at.sum() == 0) return 1L
        return memo.getOrPut(at) {
            val x = if (at[0] > 0) ways(listOf(at[0] - 1, at[1])) else 0L
            val y = if (at[1] > 0) ways(listOf(at[0], at[1] - 1)) else 0L
            x + y
        }
    }
    show("memo", ways(listOf(6, 6)))
    show("memo", memo.size)
    val reentrant = mutableMapOf<K, Int>()
    show("reentrant", reentrant.getOrPut(a) { reentrant[a] = 5; 6 })
    show("reentrant", reentrant)
    for (q in listOf(1, 2, 1)) { val w = s.getOrPut(K(q)) { if (q == 2) continue; "c$q" }; show("loop", w) }
    try { i.getOrPut(K(77)) { error("no") } } catch (t: IllegalStateException) { show("throws", K(77) in i) }
}
