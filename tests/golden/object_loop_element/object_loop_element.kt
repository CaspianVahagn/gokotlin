// P-840: an object reads the element of a loop over a map or `withIndex()`, or the parameter of a lambda that the inliner writes in place: the variables that stand for them.
// The entry of a map is live, and each object keeps the index of its own step.
interface R { fun read(): String }
class Conf { var s = "s"; val rs = mutableListOf<R>() }
inline fun once(noinline f: (Int) -> String) = f(5)
inline fun conf(noinline f: Conf.() -> Unit = { rs += object : R { override fun read() = "default " + s } }): Conf { val c = Conf(); c.f(); return c }
fun show(l: String, x: Any?) = println("$l: $x")
class M(val m: MutableMap<Int, String>) {
    fun live(): String { var out = ""; for (e in m) { val o = object : R { override fun read() = e.value }; m[1] = "this"; out += o.read() }; return out }
}
fun <K : Any, V> walk(m: Map<K, V>): List<R> { val rs = mutableListOf<R>(); for (e in m) rs += object : R { override fun read() = "${e.key}/${e.value}" }; return rs }
fun main() {
    val rs = mutableListOf<R>()
    fun flush(l: String) { show(l, rs.map { it.read() }.sorted()); rs.clear() }
    for (e in setOf("a").withIndex()) rs += object : R { override fun read() = "${e.index}${e.value}" }
    flush("set e")
    for ((i, x) in (5..7).withIndex()) rs += object : R { override fun read() = "$i$x" }
    flush("range")
    for (e in (5..7).withIndex()) rs += object : R { override fun read() = "${e.index}${e.value}" }
    flush("range e")
    for (e in listOf("a", "b").withIndex()) rs += object : R { override fun read() = "${e.index}${e.value}" }
    flush("list e")
    val m = mapOf(1 to "a", 2 to "b", 3 to "c")
    for (e in m) rs += object : R { override fun read() = "${e.key}${e.value}" }
    flush("map e")
    for (e in m) { rs += object : R { override fun read() = e.value } }
    flush("map value only")
    for (e in m) { rs += object : R { override fun read() = "$e" } }
    flush("map whole")
    for (e in m) { rs += object : R { val k = e.key; override fun read(): String { val f = { e.value }; return "$k" + f() + object : R { override fun read() = "-${e.key}" }.read() } } }
    flush("map nested")
    for (e in m) { val key = "k"; val value = "v"; rs += object : R { override fun read() = "$key$value${e.key}${e.value}" } }
    flush("names taken")
    for (e in m) { rs += object : R { val key = "k"; val value = "v"; override fun read() = "$key$value${e.key}${e.value}" } }
    flush("member names")
    for (e in m) { rs += object : R { fun f(key: String, value: String) = "$key$value${e.key}${e.value}"; override fun read() = f("k", "v") } }
    flush("member params")
    m.forEach { (k, v) -> rs += object : R { fun f(key: String, value: String) = "$key$value$k$v"; override fun read() = f("k", "v") } }
    flush("member params 2")
    show("walk", walk(mapOf("g" to 1.5)).map { it.read() })
    val mm = mutableMapOf(1 to "x")
    for (e in mm) { val o = object : R { override fun read() = e.value }; mm[1] = "q"; show("live for", o.read()) }
    for (e in mm) { val o = object : R { override fun read() = "$e" }; mm[1] = "r"; show("live whole", o.read()) }
    for (e in mm) { val f = { e.value }; mm[1] = "s"; show("live closure", f()) }
    for (e in mm) { val o = object : R { override fun read() = e.value }; mm[1] = "t"; mm.remove(1); show("removed", o.read()) }
    mm[1] = "u"
    for (e in mm) { val f = { e.value }; mm[1] = "v"; mm.remove(1); show("removed closure", f()) }
    var q = mutableMapOf(1 to "a")
    for (e in q) { val o = object : R { override fun read() = e.value }; q[1] = "b"; q = mutableMapOf(1 to "other"); show("map variable", o.read()) }
    for ((i, x) in setOf("a", "b").withIndex()) rs += object : R { override fun read() = "$i" }
    flush("set index")
    show("function value", once { x -> object : R { override fun read() = "$x" }.read() })
    show("two uses", once { x -> val y = x + 1; object : R { override fun read() = "$x$y" }.read() })
    show("receiver", conf().rs.map { it.read() })
    val x = 9
    show("name taken", once { x -> object : R { override fun read() = "$x" }.read() } + x)
    show("field", M(mutableMapOf(1 to "old")).live())
    mm[1] = "back"
    for (e in mm.entries) { val o = object : R { override fun read() = e.value }; mm[1] = "e3"; show("for entries", o.read()) }
}
