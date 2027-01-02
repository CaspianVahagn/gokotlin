// P-887: an argument that throws comes after the start, and a start that throws comes before the arguments
fun log(s: String): Int { println(s); return s.length }
fun boom(s: String): Int = throw IllegalStateException(s)

class Arg { companion object { init { println("Arg") }; fun g(n: Int) = n } }
class Parse { companion object { init { println("Parse") }; fun g(n: Int) = n } }
class Index { companion object { init { println("Index") }; fun g(n: Int) = n } }
class Value { companion object { init { println("Value") }; var v = 0 } }
class Broken { companion object { init { println("Broken"); boom("init") }; fun g(n: Int) = n } }
class Broken2 { companion object { val t = "x".toInt(); var v = 0 } }
class Nothing1 { companion object { init { println("Nothing1") }; fun g(n: Int): Nothing = throw IllegalStateException("g$n") } }

fun main() {
    try { Arg.g(boom("argument")) } catch (e: IllegalStateException) { println(e.message) } finally { println(Arg.g(log("finally"))) }
    try { Parse.g("x".toInt()) } catch (e: NumberFormatException) { println("number") }
    val xs = listOf(1, 2)
    try { println(Index.g(xs[log("abc")])) } catch (e: IndexOutOfBoundsException) { println("index") }
    try { Value.v = xs[xs.size] } catch (e: IndexOutOfBoundsException) { println("index ${Value.v}") }
    for (i in 0..1) try { println(Broken.g(log("never"))) } catch (e: ExceptionInInitializerError) { println(e.cause?.message) } catch (e: NoClassDefFoundError) { println(e.message) }
    for (i in 0..1) try { Broken2.v = log("never") } catch (e: ExceptionInInitializerError) { println("failed") } catch (e: NoClassDefFoundError) { println(e.message) }
    try { Nothing1.g(log("nothing")) } catch (e: IllegalStateException) { println(e.message) }
}
