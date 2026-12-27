// P-770: `AutoCloseable { }`, the function of the Kotlin stdlib that makes one from a lambda
class Holder(val c: AutoCloseable)

fun make(name: String): AutoCloseable = AutoCloseable { println("closed $name") }

inline fun opened(crossinline f: () -> Unit) = AutoCloseable { f() }

fun main() {
    AutoCloseable { println("closed") }.use { println("in") }
    val r = make("a").use { 42 }
    println(r)
    val a = make("b")
    println(a == a)
    println(a == make("b"))
    a.close()
    a.close()
    var n = 0
    val c = AutoCloseable { n++ }
    c.use { }
    c.use { }
    println(n)
    try {
        AutoCloseable { throw IllegalStateException("close") }.use { throw IllegalArgumentException("body") }
    } catch (e: IllegalArgumentException) {
        println(e.message + " " + e.suppressed.map { it.message })
    }
    val h = Holder(make("h"))
    h.c.use { println("held") }
    val xs = listOf(make("x"), make("y"))
    xs.forEach { it.close() }
    println(a in xs)
    opened { println("opened") }.close()
    val f: () -> Unit = { println("by ref") }
    AutoCloseable(f).use { }
}
