class Told : Exception("t") { override fun toString() = "TOLD" }
data class Data(val x: Int) : RuntimeException("d")
open class Base : Exception("b") { override fun toString() = "Base<" + message + ">" }
class Sub : Base()
interface Marked
class Iface : Exception("i"), Marked { override fun toString() = "IFACE " + message }
fun thr(e: Throwable): Nothing = throw e
fun main() {
    println(runCatching<Int> { throw Told() })
    println(runCatching<Int> { thr(Data(1)) })
    val es = listOf<Throwable>(Told(), Data(2), Sub(), Iface())
    for (e in es) { println(e); println("$e"); println(e.toString()); val a: Any = e; println(a); println(a.toString()); println("" + e); println(Result.failure<Int>(e)) }
    println(es)
    println(mapOf("k" to es[0]))
    println(es[0] to es[1])
    val w = RuntimeException(Told()); println(w.message)
    val w2 = Exception("outer", Sub()); println(w2.stackTraceToString().lines().filter { it.startsWith("Caused by") }); println(w2.cause)
    println(Told().stackTraceToString().lines()[0])
    val s = Exception("main"); s.addSuppressed(Told()); for (t in s.suppressed) println(t)
    println(listOf(Data(3)).joinToString())
    val x: Exception = Told(); println("$x " + x)
    val sb = StringBuilder(); sb.append(x); println(sb.toString())
    println(buildString { append(es[2]); appendLine(es[3]) })
}
