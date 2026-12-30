// P-847: the value of a map entry that passes through a sequence, a chain of `m.entries` or an iterator is live, as in Kotlin

interface R { fun read(): String }

class Store(val m: MutableMap<Int, String>) {
    var current: MutableMap<Int, String> = m
    fun put() { m[1] = "w" }
    fun property() = m.asSequence().map { e -> m[1] = "w"; e.value }.toList()
    fun kept(): String { val s = m.asSequence(); m[1] = "a"; return s.map { e -> put(); e.value }.joinToString() }
    fun reassigned() = current.asSequence().filter { it.key > 0 }.map { e -> current = mutableMapOf(1 to "other"); m[1] = "q"; e.value }.toList()
}

fun one() = mutableMapOf(1 to "x")
fun three() = linkedMapOf(1 to "a", 2 to "b", 3 to "c")
fun put(m: MutableMap<Int, String>) { m[1] = "w" }
inline fun <T> twice(f: () -> T): T { f(); return f() }

fun <K, V> generic(m: MutableMap<K, V>, v: V): List<V> = m.asSequence().map { e -> m[e.key] = v; e.value }.toList()

// nothing is written: the entry has the value, also behind code that nobody sees here
fun read(m: Map<Int, String>, ok: (Int) -> Boolean): List<String> = m.asSequence().filter { ok(it.key) }.map { it.value }.toList()

// the other map is another one: no read of `m`
fun copied(m: Map<Int, String>): Map<Int, String> {
    val out = mutableMapOf<Int, String>()
    m.asSequence().forEach { e -> out[e.key] = e.value; if (e.value == "x") out[0] = e.value }
    return out
}

fun operators() {
    val m = one()
    println(m.asSequence().map { e -> m[1] = "w"; e.value }.toList())
    println(m.asSequence().filter { e -> m[1] = "v"; e.value == "v" }.map { it.value }.toList())
    println(m.asSequence().filter { m[1] = "u"; true }.toList())
    println(m.asSequence().onEach { m[1] = "t" }.first())
    println(m.asSequence().fold("") { acc, e -> m[1] = "s"; acc + e.value })
    println(m.asSequence().firstOrNull { e -> m[1] = "r"; e.value == "r" }?.value)
    println(m.asSequence().firstOrNull { it.key > 5 }?.value)
    println(m.asSequence().withIndex().map { m[1] = "q"; "${it.index}${it.value.value}" }.toList())
    println(m.asSequence().withIndex().map { (i, e) -> m[1] = "p"; "$i${e.value} $e" }.toList())
    println(m.asSequence().map { (k, v) -> m[1] = "o"; "$k$v" }.toList())
    println(m.asSequence().map { e -> m[1] = "n"; { e.value } }.toList().map { it() })
    println(m.asSequence().map { e -> val o = object : R { override fun read() = "${e.key}${e.value}" }; m[1] = "m"; o }.toList().map { it.read() })
    println(m.asSequence().flatMap { e -> m.asSequence().map { f -> m[1] = "l"; e.value + f.value } }.toList())
    println(m.asSequence().associate { e -> m[1] = "k"; e.key to e.value })
    m.asSequence().forEach { e -> put(m); println(e.value) }
    m[1] = "x"
    println(m.asSequence().map { e -> twice { m[1] = "j" }; e.value }.toList())
    println(m.asSequence().map { e -> m.let(::put); e.value }.toList())
    println(m.asSequence().map { e -> m[1] = "i"; m.remove(1); e.value }.toList() + m.size.toString())
}

fun loops() {
    val l = three()
    for (e in l.asSequence().filter { it.key < 3 }) { l[e.key] = "H"; println(e.value) }
    for ((k, v) in l.asSequence().sortedBy { it.key }) { l[2] = "I"; println("$k$v") }
    for ((i, e) in l.asSequence().withIndex()) { l[2] = "J$i"; println("$i${e.value} $e") }
    for (e in l.entries.toList()) { l[3] = "K"; println(e.value) }
    val it = l.iterator()
    while (it.hasNext()) { val e = it.next(); l[2] = "L"; println(e.value) }
}

fun chains() {
    val l = three()
    println(l.asSequence().map { e -> l[2] = "B"; l[3] = "C"; "${e.key}${e.value}" }.toList())
    println(l.asSequence().sortedByDescending { it.key }.map { e -> l[1] = "one"; e.value }.toList())
    println(l.entries.toList().map { e -> l[3] = "E"; e.value })
    println(l.entries.sortedBy { -it.key }.map { e -> l[2] = "F"; e.value })
    println(l.entries.filter { it.key > 1 }.map { e -> l[3] = "G"; e.value })
    println(l.entries.reversed().joinToString { e -> l[1] = "D"; e.value })
    val s = l.asSequence().filter { l[1] = "M"; true }
    println(s.map { it.value }.toList())
}

fun main() {
    operators()
    loops()
    chains()
    println("${Store(one()).property()} ${Store(one()).kept()} ${Store(one()).reassigned()}")
    println(generic(one(), "g"))
    var v = one()
    val old = v
    println("${v.asSequence().map { e -> v[1] = "w"; v = mutableMapOf(); e.value }.toList()} $old")
    val n: MutableMap<Int, String>? = one()
    println(n?.asSequence()?.map { e -> n[1] = "w"; e.value }?.toList())
    val q: MutableMap<String, Int?> = mutableMapOf("a" to 1)
    println(q.asSequence().map { e -> q["a"] = null; e.value }.toList())
    println(read(one()) { it > 0 })
    println(copied(one()).size)
}
