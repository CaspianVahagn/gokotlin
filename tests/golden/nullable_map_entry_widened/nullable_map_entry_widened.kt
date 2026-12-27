// P-778: a `Map.Entry` of another value type where one of the two is nullable
interface Shape { fun area(): Int }
data class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
class Hold(val e: Map.Entry<String, Int?>?)

fun a(v: Map.Entry<String, Int>): Int { val q: Map.Entry<String, Int?>? = v; return q?.value ?: 0 }
fun b(v: Map.Entry<String, Int>?): Int { val q: Map.Entry<String, Int?>? = v; return q?.value ?: 0 }
fun c(v: Map.Entry<String, Int>?, w: Map.Entry<String, Int>): Int { val q: Map.Entry<String, Int?> = v ?: w; return q.value ?: 0 }
fun d(v: Map.Entry<String, Int>, b: Boolean): Int { val q: Map.Entry<String, Int?>? = if (b) v else null; return q?.value ?: 0 }
fun show(e: Map.Entry<String, Int?>?): String = if (e == null) "none" else "${e.key}:${e.value}"
fun found(m: Map<String, Sq>, k: String): Map.Entry<String, Shape>? = m.entries.firstOrNull { it.key == k }
fun known(v: Map.Entry<String, Int>?): Int { if (v == null) return -1; val q: Map.Entry<Any, Int?> = v; return q.value ?: 0 }

fun main() {
    val e = mapOf("a" to 1).entries.first()
    val none = emptyMap<String, Int>().entries.firstOrNull()
    println("${a(e) + b(e) + c(e, e) + d(e, true)} ${b(null)} ${b(none)} ${c(null, e)} ${d(e, false)} ${known(e)} ${known(none)}")
    println("${show(e)} ${show(none)} ${Hold(e).e} ${Hold(none).e == null}")
    val squares = mapOf("x" to Sq(3))
    val s: Map.Entry<String, Shape>? = squares.entries.firstOrNull()
    println("${s?.value?.area()} ${found(squares, "x")?.value?.area()} ${found(squares, "y")}")
    val es: List<Map.Entry<String, Int>?> = listOf(e, null)
    val ws: List<Map.Entry<String, Int?>?> = es
    println("$ws ${ws[0]?.value} ${ws.count { it == null }}")
    val p: Pair<Map.Entry<String, Int?>?, Int> = e to 1
    val pn: Pair<Map.Entry<Any, Any?>?, Int> = none to 1
    println("${p.first?.value} ${pn.first == null}")
}
