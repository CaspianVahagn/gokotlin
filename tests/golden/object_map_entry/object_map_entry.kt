// P-840: an object in a destructuring lambda over a map reads the names of the lambda, which are the variables of the `range` loop.
interface R { fun read(): String }
fun <T> show(l: String, x: T) = println("$l: $x")
inline fun eachOf(m: Map<Int, String>, f: (Map.Entry<Int, String>) -> Unit) { for (e in m) f(e) }
val top = mapOf(1 to "t").map { (a, b) -> object : R { override fun read() = "$a$b" } }.map { it.read() }
class Holder(val m: Map<Int, String>) {
    val pre = "p"
    fun all(): List<R> = m.map { (a, b) -> object : R { override fun read() = "$pre$a$b" } }
}
fun <K : Any, V> gen(m: Map<K, V>): List<String> { val out = mutableListOf<String>(); m.forEach { (k, v) -> val o = object : R { override fun read() = "$k/$v" }; out += o.read() }; return out }
fun main() {
    val m = mapOf(1 to "x")
    m.forEach { (a, b) -> val o = object : R { override fun read() = "$a$b" }; show("forEach", o.read()) }
    m.forEach { (a, b) -> show("both sides", a); val o = object : R { override fun read() = "$a$b" }; show("both sides", o.read() + b) }
    m.forEach { e -> val o = object : R { override fun read() = "${e.key}${e.value}" }; show("entry", o.read()) }
    m.forEach { val o = object : R { override fun read() = "${it.key}${it.value}" }; show("it", o.read()) }
    m.forEach { e -> val (a, b) = e; val o = object : R { override fun read() = "$a$b" }; show("val in body", o.read()) }
    show("map", m.map { (a, b) -> object : R { override fun read() = "$a$b" } }.map { it.read() })
    show("mapValues", m.mapValues { (a, b) -> object : R { override fun read() = "$a$b" } }.map { (k, v) -> "$k=${v.read()}" })
    show("mapKeys", m.mapKeys { (a, b) -> object : R { override fun read() = "$a$b" }.read() })
    show("filter", m.filter { (a, b) -> object : R { override fun read() = "$a$b" }.read() == "1x" })
    show("any", m.any { (a, b) -> object : R { override fun read() = "$a$b" }.read() == "1x" })
    show("all", m.all { (a, b) -> object : R { override fun read() = "$a$b" }.read() == "1y" })
    show("none", m.none { (a, _) -> object : R { override fun read() = "$a" }.read() == "1" })
    show("count", m.count { (a, b) -> object : R { override fun read() = "$a$b" }.read() == "1x" })
    show("onEach", m.onEach { (a, b) -> show("in", object : R { override fun read() = "$a$b" }.read()) }.size)
    show("flatMap", m.flatMap { (a, b) -> listOf(object : R { override fun read() = "$a$b" }.read()) })
    show("sumOf", m.entries.sumOf { (a, b) -> object : R { override fun read() = "$a$b" }.read().length })
    show("entries.forEach", m.entries.map { (a, b) -> object : R { override fun read() = "$a$b" }.read() })
    show("asSequence", m.asSequence().map { (a, b) -> object : R { override fun read() = "$a$b" }.read() }.toList())
    m.forEach { (a, b) ->
        val o = object : R {
            val f = { "$a$b" }
            fun loc(): String {
                fun g() = "$b$a"
                return g()
            }
            override fun read() = f() + loc() }
        show("lambda and local fun", o.read())
    }
    m.forEach { (a, b) ->
        class L(val s: String, val k: Int) : R { override fun read() = "$s$k" }
        show("local class", L(b, a).read())
    }
    m.forEach { (a, b) ->
        val o = object : R { override fun read(): String { val i = object : R { override fun read() = "$a$b" }; return i.read() + "!" } }
        show("nested object", o.read())
    }
    m.forEach { (a, b) -> mapOf(2 to "y").forEach { (c, d) ->
        val o = object : R { override fun read() = "$a$b$c$d" }
        show("nested walk", o.read())
    } }
    m.forEach { (a, b) -> mapOf(a + 1 to b + "z").forEach { (a, b) -> show("shadow", object : R { override fun read() = "$a$b" }.read()) } }
    m.forEach { (a, b) -> var n = a; var s = b; val o = object : R { override fun read(): String { n++; s += "+"; return "$n$s" } }; o.read(); n += 10; show("changed", o.read() + n + s) }
    var sum = 0
    m.forEach { (a, _) -> val o = object : R { override fun read(): String { sum += a; return "$sum" } }; o.read(); show("outer var", o.read()) }
    show("sum", sum)
    val fs = mutableListOf<R>()
    mapOf(1 to "a", 2 to "b", 3 to "c").forEach { (k, v) -> fs += object : R { override fun read() = "$k$v" } }
    show("kept", fs.map { it.read() }.sorted())
    eachOf(m) { (a, b) -> show("own inline", object : R { override fun read() = "$a$b" }.read()) }
    linkedMapOf(1 to "l", 2 to "m").forEach { (a, b) -> show("linked", object : R { override fun read() = "$a$b" }.read()) }
    mapOf("k" to listOf(1, 2)).forEach { (k, v) -> val (x, y) = v; show("list value", object : R { override fun read() = "$k$x$y${v.size}" }.read()) }
    show("gen", gen(mapOf("g" to 1.5)))
    show("holder", Holder(m).all().map { it.read() })
    show("top", top)
    show("fold", m.entries.fold("") { s, (a, b) -> object : R { override fun read() = "$s$a$b" }.read() })
}
