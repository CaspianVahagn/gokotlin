// P-778: an argument of an inline function whose Go type is not the one of the parameter
interface Shape { fun area(): Int }
data class Sq(val s: Int) : Shape { override fun area(): Int = s * s }

inline fun useq(q: Pair<String, Int?>): List<Any?> { val r = ArrayList<Any?>(); r.add(q.second); return r }
inline fun <R> Pair<Any, Int?>.both(f: (Any, Int?) -> R): R { val (a, b) = this; return f(a, b) }
inline fun same(q: Pair<String, Int?>): Pair<String, Int?> = q
inline fun nested(q: Pair<String, Int?>): Int = twice(q) + (q.second ?: 0)
inline fun twice(q: Pair<Any, Int?>): Int { var n = 0; for (i in 0..1) n += q.second ?: 0; return n }
inline fun area(t: Triple<Shape, Any?, Int?>): String = "${t.first.area()} ${t.second} ${t.third ?: -1}"
inline fun entry(e: Map.Entry<String, Shape?>?): String { val v = e?.value; return "${e?.key} ${v?.area()}" }
inline fun later(q: Pair<String, Int?>, crossinline f: (Int?) -> Unit): () -> Unit = { f(q.second) }
inline fun call(noinline f: () -> Int?): String { val v = f(); return if (v == null) "none" else "${v + 1}" }
// only what has one Go type is read: the argument itself
inline fun name(q: Pair<String, Int?>): String = q.first + q.first.length
fun made(): Pair<String, Int> { println("made"); return "m" to 5 }

fun main() {
    println(useq("a" to 2))
    val p = "b" to 3
    println(useq(p))
    println(p.both { a, b -> "$a${(b ?: 0) + 1}" })
    println("${same(p).second ?: 7} ${nested(p)} ${twice(made())} ${name(p)}")
    val t = Triple(Sq(2), "k", 5)
    println(area(t))
    val e = mapOf("x" to Sq(3)).entries.first()
    println("${entry(e)} ${entry(null)}")
    later(p) { println(it) }()
    val six: () -> Int = { 6 }
    println("${call(six)} ${call { null }}")
}
