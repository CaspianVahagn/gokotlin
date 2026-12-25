// P-512: a null `Chan` (and a null `Sequence`, `Result`, `Job`, `Comparator`) given to `Any?` or a type parameter is null. The output is Kotlin's rules (no JVM counterpart of Chan).
import gokotlin.concurrent.*
import kotlinx.coroutines.Job

fun gate(): Chan<Unit>? = null
fun real(): Chan<Unit>? = Chan<Unit>()
fun seq(): Sequence<Int>? = null
fun rs(): Result<Int>? = null
fun cmp(): Comparator<Int>? = null
fun sb(): Job? = null
fun <T> show(x: T) { println(x); println(x == null) }
fun <T> gen(x: T): Boolean = x is Any
fun take(x: Any?) = println("$x ${x == null} ${x is Any}")
fun ret(): Any? = gate()
fun va(vararg xs: Any?) = xs.forEach { println(it == null) }
class Box(val v: Any?)
fun main() {
    val x: Any? = gate()
    println(x == null)
    println(x)
    take(gate())
    take(real() == null)
    show(gate())
    println(gen(gate()))
    println(gen(real()))
    println(ret() == null)
    va(gate(), seq(), rs(), cmp(), sb(), real())
    println(Box(gate()).v == null)
    val l: List<Any?> = listOf(gate(), seq(), rs(), cmp(), sb())
    println(l)
    println(l.filterNotNull().size)
    val m = mutableListOf<Any?>()
    m.add(gate()); m.add(seq())
    println(m)
    val mp = mutableMapOf<String, Any?>()
    mp["a"] = gate()
    println(mp)
    val p = Pair<Any?, Any?>(gate(), seq())
    println(p)
    println(p.first == null)
    val q = gate() to 1
    val qa: Pair<Any?, Any> = q
    println(qa)
    val g = gate()
    println(g is Any)
    println(g !is Any)
    println(g as Any?)
    println(g as? Any)
    val e: Any = g ?: "none"
    println(e)
    val e2: Any? = g ?: null
    println(e2 == null)
    println(g?.let { 1 })
    when (val w: Any? = g) { null -> println("null"); else -> println("other $w") }
    when (g) { null -> println("null2"); else -> println("other2") }
    println("$g ${seq()} ${rs()}")
    println(g.toString())
    val ls: List<Chan<Unit>?> = listOf(g, null)
    println(ls)
    val la: List<Any?> = ls
    println(la)
    println(ls.filterNotNull().size)
    show(seq())
    show(rs())
    take(seq())
    take(rs())
    take(cmp())
    println(rs() is Any)
    println(seq() is Any)
    var v: Any? = 1
    v = gate()
    println(v == null)
    println(listOf<Any?>(seq()).first() == null)
}
