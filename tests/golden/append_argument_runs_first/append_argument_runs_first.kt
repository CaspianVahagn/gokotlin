// P-473 (review): an argument of `add`, `+=`, `set`, `put` ... that runs code may change the same collection. Go does not say whether `*b.Items` in `append(*b.Items, b.Grow())` is read before that call, so the call has its own statement.
class Box(val items: MutableList<Int>, val seen: MutableSet<Int>, val m: MutableMap<Int, Int>) {
    fun grow(): Int { items.add(100); return items.size }
    fun mark(): Int { seen.add(5); m[5] = 5; return 5 }
    fun a() { items.add(grow()) }
    fun b(): Boolean = items.add(grow())
    fun c() { items += grow() }
    fun d(o: Box) { o.items.add(o.grow()) }
    fun e(): Boolean = seen.add(mark())
    fun f(): Int? = m.put(mark(), 9)
    fun g() { items.addAll(listOf(grow(), grow())) }
    fun h() { items[0] = grow() }
    fun i(): Int = items.set(0, grow())
    fun j(): Int = items.removeAt(grow() - 1)
}
fun size(s: String): Int = s.length

// the getter of a companion with initialisers that run on the first use is called once per use; the variable of the other one is read where it is needed
class Config(val level: Int) {
    companion object {
        val made = mutableListOf(0)
        val limit = size("limit") + 1
        fun create(level: Int): Config { made.add(level); made += level + 1; return Config(level) }
    }
}
class Plain { companion object { val xs = mutableListOf<Int>(); fun add(i: Int) { xs.add(i) } } }

fun main() {
    val b = Box(mutableListOf(1), mutableSetOf(), mutableMapOf())
    b.a(); println(b.items); println(b.b()); println(b.items); b.c(); println(b.items); b.d(b); println(b.items)
    println(b.e()); println(b.f()); b.g(); println(b.items); b.h(); println(b.items); println(b.i()); println(b.items); println(b.j()); println(b.items)
    val xs = mutableListOf(1)
    val g = { xs.add(100); xs.size }
    xs.add(g()); println(xs); println(xs.add(g())); println(xs); xs[0] = g(); println(xs)
    Config.create(3); println(Config.made); Plain.add(1); println(Plain.xs)
}
