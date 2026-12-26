// P-531: `equals`, ranges of characters as values of a call, a `CharSequence` from a lambda; the output is that of JVM Kotlin.
fun f(n: Int, t: String?, s: String) = s.replaceFirstChar { c -> if (n > 1) c.uppercase() else if (n == 1) (t ?: "-") else "$c$c" }

fun main() {
    println(f(0, null, "ab"))
    println(f(1, null, "ab"))
    println(f(2, "x", "ab"))
    println('a'..'e')
    println("abc".indices)
    val r = 'a'..'c'
    println(r.toList())
    println("abcd".chunked(2) { it.toString() })
}
