// P-505: `finally` and `use` run when the consumer stops early or throws (Go's rule; the JVM leaves them out). The `catch` of `use` keeps the exception of the consumer.
class Res(val name: String, val fails: Boolean = false) : Closeable {
    fun lines() = listOf("$name-1", "$name-2", "$name-3")
    override fun close() { println("close $name"); if (fails) throw IllegalStateException("close failed") }
}
fun lines(r: Res): Sequence<String> = sequence { r.use { for (l in it.lines()) yield(l) }; println("behind use") }
fun steps(): Sequence<Int> = sequence {
    try {
        try { yield(1); println("behind 1"); yield(2) } finally { println("inner finally") }
        yield(3)
    } catch (e: Exception) { println("WRONG $e") } finally { println("outer finally") }
    println("end")
}
fun early(): Sequence<Int> = sequence { try { yield(1); return@sequence } finally { println("finally of the return") } }
fun cleanup(): Sequence<Int> = sequence { try { try { yield(1) } finally { throw IllegalStateException("cleanup") } } catch (e: IllegalStateException) { println("caught ${e.message}"); yield(2) } }

fun main() {
    println(lines(Res("a")).toList())
    println(lines(Res("b")).first())
    println(lines(Res("c")).take(2).toList())
    try { for (l in lines(Res("d"))) error("consumer of $l") } catch (e: IllegalStateException) { println(e.message) }
    try { for (l in lines(Res("e", fails = true))) error("consumer of $l") } catch (e: IllegalStateException) { println("${e.message}, suppressed ${e.suppressed.map { it.message }}") }
    println(steps().toList()); println(steps().first()); println(steps().take(2).toList()); println(steps().take(3).toList())
    for (x in steps()) { if (x == 2) break; println("got $x") }
    try { steps().forEach { if (it == 2) error("stop at $it") } } catch (e: IllegalStateException) { println(e.message) }
    println(early().toList()); println(early().take(1).toList())
    println(cleanup().toList())
    try { println(cleanup().first()) } catch (e: IllegalStateException) { println("the exception of the finally: ${e.message}") }
}
