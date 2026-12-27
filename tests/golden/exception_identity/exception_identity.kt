// P-730: hashCode() and equals() of an exception of the standard library; the output is that of JVM Kotlin.
class Mine(m: String) : RuntimeException(m)
open class Over(m: String) : Exception(m) { override fun equals(other: Any?) = other is Over && other.message == message
  override fun hashCode() = message.hashCode() }
data class D(val e: Exception, val t: Throwable?)
fun main() {
    val ex = RuntimeException("x")
    val ex2 = RuntimeException("x")
    println(ex.hashCode() == ex.hashCode()); println(ex.hashCode() == ex2.hashCode())
    println(ex.equals(ex)); println(ex.equals(ex2)); println(ex.equals(null)); println(ex.equals("x")); println(ex == ex2); println(ex != ex)
    val exs: List<Throwable> = listOf(IllegalArgumentException("a"), IllegalStateException(), ArithmeticException("b"), NumberFormatException("c"), NoSuchElementException(), UnsupportedOperationException(), IndexOutOfBoundsException(), NullPointerException(), ClassCastException(), Error("e"), Throwable("t"), Exception("q"), NotImplementedError(), AssertionError("a"))
    for (e in exs) println("${e.hashCode() == e.hashCode()} ${e.equals(e)} ${e.equals(ex)}")
    val iae = IllegalArgumentException("a"); println(iae.hashCode() == iae.hashCode()); println(iae.equals(iae))
    val ise = IllegalStateException("a"); println(ise.hashCode() == ise.hashCode())
    val t: Throwable? = null; println(t.hashCode()); println(t?.hashCode()); println(t?.equals(null))
    val u: Throwable? = ex; println(u?.hashCode() == ex.hashCode()); println(u.hashCode() == ex.hashCode()); println(u?.equals(ex)); println(u!!.equals(u))
    val m = Mine("m"); println(m.hashCode() == m.hashCode()); println(m.equals(m)); println(m.equals(Mine("m")))
    val o = Over("o"); println(o.hashCode() == "o".hashCode()); println(o.equals(Over("o")))
    val oe: Exception = o; println(oe.hashCode() == "o".hashCode()); println(oe.equals(Over("o")))
    println(D(ex, null) == D(ex, null)); println(D(ex, ex) == D(ex, ex2)); println(D(ex, ex).hashCode() == D(ex, ex).hashCode())
    try { error("boom") } catch (e: IllegalStateException) { println(e.hashCode() == e.hashCode()); println(e.equals(e)) }
    println(Result.failure<Int>(ex) == Result.failure<Int>(ex)); println(Result.failure<Int>(ex).hashCode() == ex.hashCode())
    println(ex.hashCode() == (ex as Any).hashCode())
}
