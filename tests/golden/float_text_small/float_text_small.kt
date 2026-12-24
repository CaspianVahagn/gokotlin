// P-485: the text of the smallest doubles and floats is JVM Kotlin's, also of a negative one
const val TINY = -4.9E-324
fun id(d: Double) = d
fun main() {
    more()
    println(4.9E-324)
    println(-4.9E-324)
    println(TINY)
    println(id(-4.9E-324))
    val x = -4.9E-324
    println(x)
    println("$x ${-x}")
    println(Double.MIN_VALUE)
    println(-Double.MIN_VALUE)
    val n: Double? = id(-4.9E-324)
    println(n)
    println(listOf(x, 1.4E-45))
    println(Float.MIN_VALUE)
    println(-1.4E-45f)
    val a: Any = x
    println(a)
    val sb = StringBuilder()
    sb.append(x).append(n)
    println(sb)
    println(listOf(x).joinToString())
}
fun more() {
    println(-0.0)
    val z = -0.0
    println(z)
    println(1 / z)
    println(id(-0.0))
    println(-0.0f)
}
