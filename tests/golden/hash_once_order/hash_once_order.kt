// P-876: the old value of `put` and `remove`, and `getOrPut`, among other expressions: what is read and changed stays in the order of Kotlin.
var log = ""
class K(val n: Int) {
    override fun hashCode(): Int { log += "h$n "; return n % 7 }
    override fun equals(other: Any?) = other is K && other.n == n
    override fun toString() = "K$n"
}
fun show(name: String, v: Any?) { println("$name $v [$log]"); log = "" }
fun four(a: Any?, b: Any?, c: Any?, d: Any?) = "$a/$b/$c/$d"
fun key(n: Int): K { log += "k$n "; return K(n) }
fun value(n: Int): Int { log += "v$n "; return n }
class Cache(var map: MutableMap<K, List<Int>>?) {
    fun evict(k: K) = map?.remove(k)?.size
    fun store(k: K, v: List<Int>) = map?.put(k, v)
    val size get() = map?.size ?: -1
}
interface Store<V> { fun swap(k: K, v: V): V?; fun take(k: K): V? }
class MapStore<V>(private val m: MutableMap<K, V> = HashMap()) : Store<V> {
    override fun swap(k: K, v: V): V? = m.put(k, v)
    override fun take(k: K): V? = m.remove(k)
}
fun main() {
    val a = K(1); val b = K(2); val i = mutableMapOf(a to 1); val s = mutableMapOf(a to "s")
    log = ""
    show("order", four(i.put(a, 2), i.size, i.put(b, 3), i[a]))
    show("order", four(i[a], i.remove(a), i[a], i.size))
    show("template", "${i.put(a, 3)} ${i[a]} ${i.remove(a)} ${i.size}")
    show("sum", (i.put(a, 1) ?: 0) + i.size)
    show("sum", i.size + (i.remove(a) ?: 0) + i.size); i[a] = 5; show("eq", i.remove(a) == i.remove(a))
    show("pair", i.size to i.remove(b))
    show("args", i.put(key(3), value(4)))
    show("args", i.put(key(3), value(5)))
    show("chain", s.put(a, s.put(a, "t")!!))
    show("s", s)
    show("elvis", s.put(key(9), s.remove(key(1)) ?: "x"))
    show("s", s)
    val c = Cache(mutableMapOf(a to listOf(1, 2)))
    show("cache", c.evict(a))
    show("cache", c.evict(a))
    show("cache", c.store(a, listOf(3)))
    show("cache", c.store(a, listOf()))
    show("cache", c.size); c.map?.remove(a)
    show("cache", c.size); c.map = null; show("cache", c.evict(a))
    show("cache", c.store(a, listOf()))
    val st: Store<Int> = MapStore()
    show("store", st.swap(a, 1))
    show("store", st.swap(a, 2))
    show("store", st.take(a))
    show("store", st.take(a)); val ss: Store<String?> = MapStore()
    show("store", ss.swap(a, null))
    show("store", ss.swap(a, "x"))
    show("store", ss.take(a))
    show("store", ss.take(a))
    a.let { i.put(it, 1) }; show("let", i); val old = a.let { i.put(it, 2) }; show("let", old); b.also { i.put(it, 9) }; val r = run { i.remove(b) }; show("run", r); with(i) { put(a, 8); remove(b) }.let { show("with", it) }
    val t = try { i.remove(a) } catch (e: Exception) { -1 } finally { i.put(b, 1) }; show("try", t); if (i.containsKey(b)) i.remove(b) else i.put(b, 2)
    show("if", i); val u = if (i.containsKey(b)) i.remove(b) else i.put(b, 2)
    show("if", u); val w: Any? = when { i.isEmpty() -> i.put(a, 1); else -> i.put(b, 5) }; show("when", w)
    while (i.remove(b) != null) { show("while", i) }; do { i.put(a, i.size) } while (i.put(b, 1) == null)
    show("do", i); val it = i.remove(a)!!; show("bang", it + 1); val x: Int = i.remove(b) ?: return; show("return", x); var n: Int? = null; n = i.put(a, 3)
    show("assign", n); n = i.put(a, 4)
    show("assign", n); val smart = i.remove(a); if (smart != null) show("smart", smart + 1)
    val g = mutableMapOf<K, MutableList<Int>>(); for (q in 1..4) g.getOrPut(key(q % 2)) { mutableListOf() } += q; show("lists", g); for (q in 1..4) g.getOrPut(key(q % 2)) { mutableListOf() }.add(q)
    show("lists", g); g.getOrPut(a) { mutableListOf() }.clear()
    show("lists", g)
    show("last", g.getOrPut(b) { mutableListOf() }.also { it.add(1) }); g.getOrPut(b) { mutableListOf() }.also { it.add(2) }; show("lists", g)
    val deep = mutableMapOf<K, MutableMap<K, Int>>()
    show("deep", deep.getOrPut(a) { mutableMapOf() }.getOrPut(b) { 1 })
    show("deep", deep.getOrPut(a) { mutableMapOf() }.put(b, 2)); deep.getOrPut(a) { mutableMapOf() }[b] = 7; show("deep", deep)
    show("deep", four(deep.getOrPut(a) { mutableMapOf() }.size, deep.remove(a), deep.getOrPut(a) { mutableMapOf() }, deep.size))
    val p = mutableMapOf<K, Int>()
    show("sumOr", p.getOrPut(a) { 2 } + p.getOrPut(a) { 3 } * p.size)
    show("arg", four(p.getOrPut(b) { p.size }, p.size, p.put(b, 9), p.getOrPut(b) { 0 })); val lam = { k: K -> p.getOrPut(k) { k.n } }; show("lam", lam(K(5))); val cond = if (p.size > 2) p.getOrPut(a) { 1 } else 0; show("cond", cond)
    show("while", generateSequence(1) { it + 1 }.take(3).map { p.getOrPut(K(it)) { it * 10 } }.toList())
    val hm = HashMap<K, Int>()
    show("hashMap", hm.put(a, 1))
    show("hashMap", hm.put(a, 2)); val lm = LinkedHashMap<K, Int>()
    show("linked", lm.put(a, 1))
    show("linked", lm.put(a, 2))
    show("linked", lm.getOrPut(a) { 3 })
    show("linked", lm.remove(a)); val li = LinkedHashMap<String, Int>()
    show("linked", li.put("a", 1))
    show("linked", li.put("a", 2))
    show("linked", li.getOrPut("a") { 3 })
    show("linked", li.remove("a")); val fl = mutableMapOf(1.5f to 1)
    show("float", fl.put(1.5f, 2))
    show("float", fl.remove(1.5f))
}
