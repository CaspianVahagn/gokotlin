// P-864: a value class over a nullable function that holds null is a value. It writes its own `equals` and `hashCode`: Go does not compare functions, and Kotlin on the JVM does not
// allow the two members, so the expected output is not from a JVM run.
value class Handler(val f: ((Int) -> Int)?) {
    override fun equals(other: Any?): Boolean = other is Handler && (other.f == null) == (f == null)
    override fun hashCode(): Int = if (f == null) 0 else 1
    override fun toString(): String = if (f == null) "Handler(null)" else "Handler(f)"
}
fun <T> isNull(t: T): Boolean = t == null
fun isNullAny(x: Any?): Boolean = x == null
fun main() {
    val h = Handler { it + 1 }
    val none = Handler(null)
    println(h.f!!(3))
    println("${isNull(none)} ${isNullAny(none)} $none")
    println(listOf(none, h))
    println(listOf<Any?>(none, null))
    println("${none == Handler(null)} ${none == h}")
    val a: Any? = none
    println("${a is Handler} ${a.hashCode()} ${none to 1}")
    val n: Handler? = null
    println("${isNull(n)} ${isNull<Handler?>(none)}")
    println(setOf(h, none, Handler(null)).size)
}
