// P-847: a write of the walked map through a callable reference in a `val`

fun one() = mutableMapOf(1 to "x")
fun put(m: MutableMap<Int, String>) { m[1] = "p" }
fun set(m: MutableMap<Int, String>, k: Int, v: String) { m[k] = v }
fun drop(m: MutableMap<Int, String>) { m.remove(1) }
fun show(k: Int) { println("key $k") }
class Store(val m: MutableMap<Int, String>) { fun put() { m[1] = "s" } }

fun main() {
    val a = one(); val f = ::put
    a.forEach { e -> f(a); println(e.value) }
    a[1] = "x"
    for (e in a) { f(a); println(e.value) }
    a[1] = "x"
    println(a.map { e -> f.invoke(a); e.value })
    a[1] = "x"
    println(a.asSequence().map { e -> f(a); e.value }.toList())
    val b = one(); val g = ::set
    for (e in b.entries) { g(b, e.key, "q"); println(e.value) }
    val c = one(); val bound = c::put
    println(c.map { e -> bound(1, "r"); e.value })
    val s = Store(one()); val h = s::put
    println(s.m.mapValues { e -> h(); e.value })
    val d = one(); val i = ::drop
    println(d.map { e -> d[1] = "t"; i(d); e.value })
    val u = one()
    fun local() { u[1] = "u" }
    val j = ::local
    println(u.filter { e -> j(); e.value == "u" })
    // a function that writes no map: the loop has the value
    val k = ::show
    for (e in one()) { k(e.key); println(e.value) }
}
