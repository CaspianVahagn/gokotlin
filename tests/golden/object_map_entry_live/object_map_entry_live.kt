// P-845: an object in the lambda of a function of a map reads the current value of the entry, as a function literal there does; what is a copy in Kotlin (`(k, v)`, `val v = e.value`) stays one.
interface R { fun read(): String }
abstract class Base(val b: String) { abstract fun r(): String }
fun <T> show(l: String, x: T) = println("$l: $x")
fun mm() = mutableMapOf(1 to "x")
fun put(m: MutableMap<Int, String>) { m[1] = "p" }
inline fun eachOf(m: Map<Int, String>, f: (Map.Entry<Int, String>) -> Unit) { for (e in m) f(e) }
inline fun <T> twice(m: Map<Int, String>, f: (Map.Entry<Int, String>) -> T): List<T> { val out = mutableListOf<T>(); for (e in m) { out += f(e); out += f(e) }; return out }
inline fun writer(m: MutableMap<Int, String>) = m.map { e -> val o = object { fun r() = e.value }; m[1] = "w"; o }.map { it.r() }
inline fun keepAll(m: MutableMap<Int, String>, f: (Map.Entry<Int, String>) -> R): R { var r: R? = null; for (e in m) { r = f(e); m[1] = "after" }; return r!! }
class Holder(val m: MutableMap<Int, String>) {
    fun all() = m.map { e -> val o = object : R { override fun read() = "${m.size}${e.value}" }; change(); o.read() }
    fun change() { m[1] = "c" }
}
fun <K : Any> gen(k: K) { val m = mutableMapOf(k to "x"); m.forEach { e -> val o = object : R { override fun read() = "${e.key}${e.value}" }; m[k] = "w"; show("gen", o.read()) } }
fun unchanged(m: Map<Int, String>): List<R> = m.map { e -> object : R { override fun read() = e.value } }
fun main() {
    run { val m = mm(); m.forEach { e -> val o = object : R { override fun read() = e.value }; m[1] = "w"; show("forEach", o.read()) } }
    run { val m = mm(); m.forEach { e -> val o = object : R { override fun read() = "${e.key}${e.value}" }; m[1] = "w"; show("key", o.read()) } }
    run { val m = mm(); m.forEach { e -> val o = object : R { override fun read() = "$e" }; m[1] = "w"; show("whole", o.read()) } }
    run { val m = mm(); m.forEach { (k, v) -> val o = object : R { override fun read() = "$k$v" }; m[1] = "w"; show("destructured", o.read()) } }
    run { val m = mm(); m.forEach { e -> val v = e.value; val o = object : R { override fun read() = "$v${e.value}" }; m[1] = "w"; show("val", o.read()) } }
    run { val m = mm(); m.forEach { e -> val (k, v) = e; val o = object : R { override fun read() = "$k$v${e.value}" }; m[1] = "w"; show("val (k, v)", o.read()) } }
    run { val m = mm(); m.forEach { e -> val o = object : R { val v = e.value; override fun read() = v + e.value }; m[1] = "w"; show("property", o.read()) } }
    run { val m = mm(); m.forEach { e -> val o = object : R { override fun read() = e.value }; show("before", o.read()); m[1] = "w"; show("after", o.read() + e.value) } }
    run { val m = mm(); m.forEach { e -> m[1] = "w"; val o = object : R { override fun read() = e.value }; show("made after", o.read()); m[1] = "z"; show("made after 2", o.read()) } }
    run { val m = mm(); m.forEach { e -> val o = object : R { fun w() { m[1] = "o" }; override fun read(): String { w(); return e.value } }; show("writes itself", o.read()) } }
    run { val m = mm(); m.forEach { e -> val o = object : R { override fun read() = e.value }; put(m); show("function", o.read()) } }
    run { val m = mm(); m.forEach { e -> val o = object : R { override fun read() = e.value }; m.getOrPut(1) { "q" }; m[1] += "+"; show("+=", o.read()) } }
    run { val m = mm(); m.forEach { e -> val o = object : R { override fun read(): String { val i = object : R { override fun read() = e.value }; return i.read() + "!" } }; m[1] = "w"; show("nested object", o.read()) } }
    run { val m = mm(); m.forEach { e -> val o = object : R { val i = object : R { override fun read() = e.value }; override fun read() = i.read() + e.key }; m[1] = "w"; show("nested in property", o.read()) } }
    run { val m = mm(); m.forEach { e -> val o = object : R { override fun read() = { e.value }() }; m[1] = "w"; show("lambda in object", o.read()) } }
    run { val m = mm(); m.forEach { e -> val f = { object : R { override fun read() = e.value } }; m[1] = "w"; show("object in lambda", f().read()) } }
    run { val m = mm(); m.forEach { e -> val o = object : R { override fun read() = e.value }; m.remove(1); show("removed", o.read()) } }
    run { val m = mm(); m.forEach { e -> val o = object : R { override fun read() = e.value }; m[1] = "w"; m.remove(1); show("written, removed", o.read()) } }
    run { val m = mm(); m.forEach { e -> val o = object : R { override fun read() = "${e.key}${e.value}" }; m[1] = "w"; show("rw 1", o.read()); m[1] = "ww"; m.remove(1); show("rw 2", o.read()) } }
    run { val m = mm(); for (e in m) listOf(5).forEach { n -> val o = object : R { override fun read() = "$n${e.value}" }; m[1] = "w"; show("for, inner lambda", o.read()) } }
    run { val m = mm(); val n = mutableMapOf(1 to "n"); m.forEach { e -> n.forEach { f -> val o = object : R { override fun read() = e.value + f.value }; m[1] = "w"; n[1] = "u"; show("two maps", o.read()) } } }
    run { val m = mm(); show("map kept", m.map { e -> val o = object : R { override fun read() = e.value }; m[1] = "w"; o }.map { it.read() }) }
    run { val m = mm(); show("map own member", m.map { e -> val o = object { fun r() = e.value }; m[1] = "w"; o }.map { it.r() }) }
    run { val m = mm(); show("filter", m.filter { e -> val o = object : R { override fun read() = e.value }; m[1] = "w"; o.read() == "w" }) }
    run { val m = mm(); show("filter same", m.filter { e -> object : R { override fun read() = e.value }.read() == "x" }) }
    run { val m = mm(); show("mapValues", m.mapValues { e -> val o = object : R { override fun read() = e.value }; m[1] = "w"; o.read() }) }
    run { val m = mm(); m.entries.forEach { e -> val o = object : R { override fun read() = e.value }; m[1] = "w"; show("entries.forEach", o.read()) } }
    run { val m = mm(); m.entries.forEach { e -> val o = object : R { override fun read() = "$e${e.key}" }; m[1] = "w"; show("entries whole", o.read()) } }
    run { val m = mm(); m.entries.forEach { (k, v) -> val o = object : R { override fun read() = "$k$v" }; m[1] = "w"; show("entries destructured", o.read()) } }
    run { val m = mm(); show("entries.map own", m.entries.map { e -> val o = object { fun r() = e.value }; m[1] = "w"; o }.map { it.r() }) }
    run { val m = mm(); m.entries.forEach { e -> val o = object : R { override fun read() = e.value }; m[1] = "w"; m.remove(1); show("entries removed", o.read()) } }
    run { val m = mm(); show("fold", m.entries.fold("s") { s, e -> val o = object : R { override fun read() = s + e.value }; m[1] = "w"; o.read() }) }
    run { val m = mm(); eachOf(m) { e -> val o = object : R { override fun read() = "${e.key}${e.value}" }; m[1] = "w"; show("own inline", o.read()) } }
    run { val m = linkedMapOf(1 to "x"); m.forEach { e -> val o = object : R { override fun read() = e.value }; m[1] = "w"; show("linked", o.read()) } }
    run { val m = linkedMapOf(1 to "x"); m.entries.forEach { e -> val o = object : R { override fun read() = e.value }; m[1] = "w"; m.remove(1); show("linked entries", o.read()) } }
    run { var m = mm(); val p = m; m.forEach { e -> val o = object : R { override fun read() = e.value }; m = mutableMapOf(1 to "other"); p[1] = "w"; show("var map", o.read()) } }
    run { val m = mutableMapOf<Int, String?>(1 to "x"); m.forEach { e -> val o = object : R { override fun read() = "${e.value == null}" }; m[1] = null; show("null value", o.read()) } }
    run { val m = mm(); m.forEach { e -> val x = e; val o = object : R { override fun read() = x.value }; m[1] = "w"; show("alias", o.read()) } }
    run { val m = mm(); m.forEach { e -> val o = object : Base(e.value) { override fun r() = b + e.value }; m[1] = "w"; show("super argument", o.r()) } }
    run { val m = mm(); m.forEach { e -> val o = object : R { override fun read() = e.value }; val p: R = object : R by o { override fun toString() = "q" }; m[1] = "w"; show("delegate", p.read()) } }
    run { val m = mm(); m.forEach { e -> val o = object : R { override fun read(): String = listOf(3).map { n -> object : R { override fun read() = "$n${e.value}" } }.first().read() }; m[1] = "w"; show("object in lambda in object", o.read()) } }
    run { val m = mm(); val kept = mutableListOf<R>(); m.forEach { e -> kept += object : R { override fun read() = e.value }; m[1] = "w" }; show("kept", kept.map { it.read() }) }
    run { val m = mm(); show("inline fun own 2", writer(m) + writer(m)) }
    run { val m = mm(); show("twice R", twice(m) { e -> val o: R = object : R { override fun read() = e.value }; m[1] = m[1] + "w"; o }.map { it.read() }) }
    run { val m = mm(); show("after", keepAll(m) { e -> object : R { override fun read() = e.value } }.read()) }
    run { val m = mm(); for (e in m) { val o = object : R { override fun read() = e.value }; run { val p = object : R { override fun read() = o.read() + e.value }; m[1] = "w"; show("for run", p.read()) } } }
    run { val m = mm(); m.forEach { e -> e.let { f -> val o = object : R { override fun read() = f.value }; m[1] = "w"; show("let", o.read()) } } }
    run { val m = mm(); m.forEach { e -> with(e) { val o = object : R { override fun read() = value }; m[1] = "w"; show("with", o.read()) } } }
    run { val m = mm(); m.forEach { e -> m.forEach { f -> val o = object : R { override fun read() = e.value + f.value }; m[1] = "w"; show("same map twice", o.read()) } } }
    run { val m = mm(); m.forEach { e -> val o = object : R { override fun read() = e.value }; val f = { m[1] = "w" }; f(); show("write in lambda", o.read()) } }
    run { val m = mm(); m.forEach { e -> val o = object : R { fun w() { m[1] = "a"; m.remove(1) }; override fun read(): String { w(); return e.value } }; show("object writes, removes", o.read()) } }
    run { val m = mm(); m.forEach { e -> val o = object : R { override fun read() = e.value }; show("nothing written", m.filter { (_, v) -> v == o.read() }) } }
    show("holder", Holder(mm()).all())
    gen("k")
    gen(7)
    show("unchanged", unchanged(mm()).map { it.read() })
}
