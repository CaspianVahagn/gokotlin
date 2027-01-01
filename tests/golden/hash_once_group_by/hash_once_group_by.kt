// P-876: `groupBy` asks a key for its hashCode as often as on the JVM, and before the lambda of the value runs.
var log = ""
class K(val n: Int) {
    override fun hashCode(): Int { log += "h$n "; return n % 7 }
    override fun equals(other: Any?) = other is K && other.n == n
    override fun toString() = "K$n"
}
fun show(name: String, v: Any?) { println("$name $v [$log]"); log = "" }
fun f(k: K): Int { log += "f${k.n} "; return k.n }
fun nul(k: K): String? = if (k.n == 1) null else "s"
fun main() {
    val xs = listOf(K(1), K(2), K(1)); log = ""
    show("plain", xs.groupBy { it })
    show("field", xs.groupBy({ it }, { it.n }))
    show("call", xs.groupBy({ it }, { f(it) }))
    show("const", xs.groupBy({ it }, { 1 }))
    show("plus", xs.groupBy({ it }, { it.n + 1 }))
    show("null", xs.groupBy({ it }, { nul(it) }))
    show("ref", xs.groupBy({ it }, ::f))
    show("chain", listOf(1, 2, 1).map { K(it) }.groupBy { it })
    show("chain", listOf(1, 2, 1).filter { it > 0 }.map { K(it) }.groupBy({ it }, { f(it) }))
    show("seq", xs.asSequence().map { it }.groupBy({ it }) { f(it) })
    show("array", xs.toTypedArray().groupBy({ it }) { listOf(f(it)) })
    val group = 3; val groups = 4; show("names", xs.groupBy({ it }) { group + groups + f(it) })
    try { xs.groupBy({ it }) { if (it.n == 2) error("stop") else it.n } } catch (e: IllegalStateException) { show("throws", e.message) }
    fun stop(): Any { xs.groupBy({ it }) { if (it.n == 2) return "returned" else it.n }; return "end" }
    show("return", stop())
    show("ints", listOf(1, 2, 1).groupBy({ it }) { f(K(it)) })
    show("nested", xs.groupBy({ it }) { k -> xs.groupBy({ it }) { f(it) + k.n }.size })
}
