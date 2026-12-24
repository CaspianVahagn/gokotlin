// P-462 (Q1180, Q1181): x.toString() of a nullable value, a function value as an Any; the output is JVM Kotlin's.
class P(val a: Int) { override fun toString() = "P$a" }
enum class Co { R, G }
fun none(): (() -> Unit)? = null
fun some(): (() -> Unit)? = {}
fun <T> txt(t: T) = t.toString()
fun <T : Any> txt2(t: T?) = t.toString()
var calls = 0
fun eff(): (() -> Unit)? { calls++; return null }
// the text of a function value is its address (another one on the JVM), so it is only compared with itself and never printed
fun printed(g: () -> Unit) {
    println(g)
}

fun main() {
    val h: () -> Unit = {}
    println("$h" == h.toString())
    println("$h" != "null")
    println(listOf(h).toString() == "[$h]")
    if (calls > 0) printed(h)
    val n = none()
    val f = some()
    val a: Any? = 1
    val z: Any? = null
    println(a.toString())
    println(z.toString())
    println(n.toString())
    val i: Int? = 5
    val i0: Int? = null
    val s: String? = "s"
    val d: Double? = 2.0
    val c: Char? = 'x'
    println(i.toString() + i0.toString() + s.toString() + d.toString() + c.toString())
    val p: P? = P(1)
    val p0: P? = null
    val co: Co? = Co.R
    val co0: Co? = null
    println(p.toString() + p0.toString() + co.toString() + co0.toString())
    val l: List<Int>? = listOf(1)
    val l0: List<Int>? = null
    val m: Map<String, Int?>? = mapOf("a" to null)
    println(l.toString() + l0.toString() + m.toString())
    println(txt(1) + txt<Int?>(null) + txt(p0) + txt2(p) + txt2<Int>(null) + txt(l0))
    val e: Exception? = null
    println(e.toString())
    val pr: Pair<Int, String>? = 1 to "x"
    println(pr.toString())
    println(z.toString().length)
    z.toString()
    println("${n is Any} ${f is Any} ${n !is Any} ${n is Any?} ${n !is Any?}")
    println((n as Any?) == null)
    println((f as Any?) == null)
    println((n as? Any) == null)
    try { val q = n as Any; println("no $q") } catch (e: NullPointerException) { println("NPE") }
    val q = f as Any
    println(q == null)
    val g: () -> Unit = {}
    println(g is Any)
    println((g as Any?) == null)
    println((g as? Any) == null)
    println((g as Any) == g)
    println(eff() is Any)
    println(eff() is Any?)
    println(calls)
    when (n) { is Any -> println("any"); else -> println("null") }
    val w = if (f is Any) f else null
    println(w == null)
    val ub: UInt? = 5u
    println(ub.toString())
    val lo: Long? = null
    println(lo.toString())
    val arr: IntArray? = null
    println(arr.toString())
    val x = listOf<Any?>(1, null, "s").map { it.toString() }
    println(x)
    println(listOf(1, null).joinToString { it.toString() })
}
